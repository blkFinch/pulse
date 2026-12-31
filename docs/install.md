# Install Pulse

## Debug build

Build and install the debug app:

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug application ID is `com.blkfinch.pulse.debug`, so it can be installed beside a release build (`com.blkfinch.pulse`). Debug builds do not need release signing credentials.

## Release signing setup

Create a dedicated PKCS12 keystore in a secure location outside this repository. Keep a protected backup of the production keystore outside the repository; losing it prevents signed in-place upgrades.

```sh
keytool -genkeypair \
  -keystore /secure/path/pulse-release.p12 \
  -storetype PKCS12 \
  -alias pulse-release \
  -keyalg RSA -keysize 3072 -validity 10000
```

Set the keystore path and alias, then enter the passwords interactively so no secret is stored in shell history or committed. Alternatively, inject the values into the process environment from a secret manager. Never put literal passwords in scripts, shell history, or this repository.

```bash
export PULSE_KEYSTORE_PATH=/secure/path/pulse-release.p12
export PULSE_KEY_ALIAS=pulse-release
read -r -s -p 'Keystore password: ' PULSE_KEYSTORE_PASSWORD; echo
export PULSE_KEYSTORE_PASSWORD
read -r -s -p 'Key password: ' PULSE_KEY_PASSWORD; echo
export PULSE_KEY_PASSWORD
```

Build the signed release APK:

```sh
./gradlew :app:assembleRelease
```

The release application ID remains `com.blkfinch.pulse`. Missing release credentials stop release task configuration with a named error. Debug-only builds and tests do not require these variables. `ci/test-signing.sh` creates a short-lived self-signed keystore to verify release packaging in an isolated temporary copy of the checkout. It asserts the APK package is exactly `com.blkfinch.pulse` with the version code from `app/build.gradle.kts`, verifies that production checkout APK outputs are unchanged, and is for CI verification only, not a production key.

## Verify a signed v1-to-v2 upgrade

Use synthetic records only. The v1 revision is commit `29800fc41e2a9b97922b9ad736d247a1947b4e24`. The v2 revision is the merged PR #16 commit `42330ac09577d3ca996e65238520bddd36d7732f`, which contains version code 2, Room schema version 2 and the explicit v1-to-v2 migration. Keep the same application ID and signing key for both APKs.

1. Set the four release environment variables as above, then check out v1 and build its unsigned release APK:

   ```sh
   git checkout 29800fc41e2a9b97922b9ad736d247a1947b4e24
   ./gradlew :app:assembleRelease
   ```

2. Sign the v1 APK with the release keystore. Use the installed Android build-tools version in place of `<version>`; `env:` lets `apksigner` read passwords without putting them in the command arguments.

   ```sh
   "$ANDROID_HOME/build-tools/<version>/apksigner" sign \
     --ks "$PULSE_KEYSTORE_PATH" \
     --ks-key-alias "$PULSE_KEY_ALIAS" \
     --ks-pass env:PULSE_KEYSTORE_PASSWORD \
     --key-pass env:PULSE_KEY_PASSWORD \
     --out /tmp/pulse-v1-signed.apk \
     app/build/outputs/apk/release/app-release-unsigned.apk
   adb install /tmp/pulse-v1-signed.apk
   ```

3. Open v1 and create synthetic check-ins, an event type and linked event occurrences. Close and reopen the app to confirm the v1 data is persisted.
4. Check out the immutable v2 revision and build with the same signing variables and keystore:

   ```sh
   git checkout 42330ac09577d3ca996e65238520bddd36d7732f
   ./gradlew :app:assembleRelease
   adb install -r app/build/outputs/apk/release/app-release.apk
   ```

5. Reopen Pulse and verify the original IDs, timestamps, ratings and event-to-type links survived the in-place update. Run the instrumentation tests on a device or emulator:

   ```sh
   ./gradlew :app:connectedDebugAndroidTest
   ```

   This runs the full connected instrumentation suite, including `com.blkfinch.pulse.data.DatabaseMigrationTest` (Gradle's connected Android test task does not support `--tests` filtering). The migration test itself seeds the v1 schema with synthetic rows, upgrades it to v2, checks those values, and confirms the composite index through `EXPLAIN QUERY PLAN`.
