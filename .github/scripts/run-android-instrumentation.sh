#!/usr/bin/env bash
set -euo pipefail

readonly DIAGNOSTICS_DIR="build/ci/instrumentation-diagnostics"
readonly TEST_RESULTS_DIR="app/build/outputs/androidTest-results/connected"
readonly DIAG_TIMEOUT_SECONDS=15

run_best_effort() {
  local output_file="$1"
  shift
  if command -v timeout >/dev/null 2>&1; then
    timeout -k 5 "${DIAG_TIMEOUT_SECONDS}" "$@" > "${output_file}" 2>&1 || {
      local cmd_status=$?
      echo "[diagnostic] Command failed (exit ${cmd_status}): $*" >&2
    }
  else
    "$@" > "${output_file}" 2>&1 || {
      local cmd_status=$?
      echo "[diagnostic] Command failed (exit ${cmd_status}): $*" >&2
    }
  fi
}

collect_diagnostics() {
  local status="$1"
  trap - EXIT

  if [[ "${status}" -eq 0 ]]; then
    return 0
  fi

  set +e
  set +o pipefail

  echo "::warning::Instrumentation run failed with exit code ${status}; collecting diagnostics in ${DIAGNOSTICS_DIR}." >&2

  if mkdir -p "${DIAGNOSTICS_DIR}" 2>/dev/null; then
    {
      echo "exit_code=${status}"
      echo "timestamp_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || echo unknown)"
    } > "${DIAGNOSTICS_DIR}/summary.txt" 2>/dev/null || true

    run_best_effort "${DIAGNOSTICS_DIR}/adb-devices.txt" adb devices -l
    run_best_effort "${DIAGNOSTICS_DIR}/adb-state.txt" adb get-state
    run_best_effort "${DIAGNOSTICS_DIR}/emulator-avd-name.txt" adb emu avd name
    run_best_effort "${DIAGNOSTICS_DIR}/device-props.txt" adb shell getprop
    run_best_effort "${DIAGNOSTICS_DIR}/logcat.txt" adb logcat -d
  else
    echo "[diagnostic] Failed to create diagnostics directory: ${DIAGNOSTICS_DIR}" >&2
  fi

  exit "${status}"
}

trap 'collect_diagnostics $?' EXIT

echo "Checking connected Android device..."
adb_devices_output="$(adb devices -l)"
printf '%s\n' "${adb_devices_output}"

sdk_version="$(adb shell getprop ro.build.version.sdk | tr -d '\r' | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')"
cpu_abi="$(adb shell getprop ro.product.cpu.abi | tr -d '\r' | sed 's/^[[:space:]]*//;s/[[:space:]]*$//')"

echo "Detected device SDK: ${sdk_version}"
echo "Detected device ABI: ${cpu_abi}"

if [[ "${sdk_version}" != "34" ]]; then
  echo "::error::Expected Android SDK 34, got '${sdk_version}'." >&2
  exit 1
fi

if [[ "${cpu_abi}" != "x86_64" ]]; then
  echo "::error::Expected device CPU ABI x86_64, got '${cpu_abi}'." >&2
  exit 1
fi

echo "Running connected instrumentation tests..."
./gradlew :app:connectedDebugAndroidTest --no-daemon --stacktrace

echo "Validating connected-test JUnit XML reports in ${TEST_RESULTS_DIR}..."
if ! command -v python3 >/dev/null 2>&1; then
  echo "::error::python3 is required to validate connected-test JUnit XML reports." >&2
  exit 1
fi

python3 - "${TEST_RESULTS_DIR}" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def local_name(tag: str) -> str:
    return tag.split("}", 1)[-1] if "}" in tag else tag


def parse_nonneg_int(element: ET.Element, attr: str, xml_path: Path) -> int:
    raw = element.attrib.get(attr)
    if raw is None or raw == "":
        return 0
    try:
        value = int(raw)
    except ValueError as exc:
        raise ValueError(
            f"{xml_path}: invalid integer for {local_name(element.tag)}.{attr}: {raw!r}"
        ) from exc
    if value < 0:
        raise ValueError(
            f"{xml_path}: negative value for {local_name(element.tag)}.{attr}: {value}"
        )
    return value


def main() -> int:
    if len(sys.argv) != 2:
        print("::error::Expected test results directory argument.", file=sys.stderr)
        return 2

    results_dir = Path(sys.argv[1])
    if not results_dir.is_dir():
        print(f"::error::Connected test results directory not found: {results_dir}", file=sys.stderr)
        return 1

    xml_files = sorted(path for path in results_dir.rglob("*.xml") if path.is_file())
    if not xml_files:
        print(f"::error::No JUnit XML reports found under {results_dir}", file=sys.stderr)
        return 1

    executed = 0
    skipped = 0
    failures = 0
    errors = 0
    suite_reported_failures = 0
    suite_reported_errors = 0
    executed_cases = []
    skipped_cases = []
    failed_cases = []

    for xml_path in xml_files:
        try:
            tree = ET.parse(xml_path)
        except (ET.ParseError, OSError, UnicodeDecodeError) as exc:
            print(f"::error::Failed to parse JUnit XML report {xml_path}: {exc}", file=sys.stderr)
            return 1

        root = tree.getroot()
        root_name = local_name(root.tag)
        if root_name not in {"testsuite", "testsuites"}:
            print(
                f"::error::Unexpected root element <{root_name}> in JUnit XML report {xml_path}",
                file=sys.stderr,
            )
            return 1

        for elem in root.iter():
            name = local_name(elem.tag)
            if name in {"testsuite", "testsuites"}:
                try:
                    suite_reported_failures += parse_nonneg_int(elem, "failures", xml_path)
                    suite_reported_errors += parse_nonneg_int(elem, "errors", xml_path)
                except ValueError as exc:
                    print(f"::error::{exc}", file=sys.stderr)
                    return 1

        for testcase in (elem for elem in root.iter() if local_name(elem.tag) == "testcase"):
            class_name = testcase.attrib.get("classname", "").strip()
            test_name = testcase.attrib.get("name", "").strip()
            full_name = f"{class_name}.{test_name}" if class_name else (test_name or "<unnamed>")
            child_names = {local_name(child.tag) for child in testcase}

            has_failure = "failure" in child_names
            has_error = "error" in child_names
            has_skipped = "skipped" in child_names

            if has_failure or has_error:
                if has_failure:
                    failures += 1
                if has_error:
                    errors += 1
                executed += 1
                failed_cases.append(full_name)
            elif has_skipped:
                skipped += 1
                skipped_cases.append(full_name)
            else:
                executed += 1
                executed_cases.append(full_name)

    print(f"JUnit XML reports parsed: {len(xml_files)}")
    print(f"Executed test cases: {executed}")
    print(f"Skipped test cases: {skipped}")
    print(f"Failed test cases: {failures}")
    print(f"Error test cases: {errors}")

    if executed_cases:
        print("Executed tests:")
        for name in executed_cases:
            print(f"  - {name}")
    if skipped_cases:
        print("Skipped tests:")
        for name in skipped_cases:
            print(f"  - {name}")
    if failed_cases:
        print("Failed/error tests:", file=sys.stderr)
        for name in failed_cases:
            print(f"  - {name}", file=sys.stderr)

    if failures > 0 or errors > 0 or suite_reported_failures > 0 or suite_reported_errors > 0:
        print(
            "::error::Connected test reports contain failures or errors "
            f"(testcase_failures={failures}, testcase_errors={errors}, "
            f"suite_failures={suite_reported_failures}, suite_errors={suite_reported_errors}).",
            file=sys.stderr,
        )
        return 1

    if executed == 0:
        print(
            "::error::Connected test reports contain zero executed (non-skipped) test cases "
            f"(skipped={skipped}).",
            file=sys.stderr,
        )
        return 1

    return 0


if __name__ == "__main__":
    sys.exit(main())
PY
