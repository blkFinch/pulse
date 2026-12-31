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

Set the keystore path, alias and passwords in your shell or secret manager. Do not commit them:

```sh
export PULSE_KEYSTORE_PATH=/secure/path/pulse-release.p12
export PULSE_KEY_ALIAS=pulse-release
export PULSE_KEYSTORE_PASSWORD='your-keystore-password'
export PULSE_KEY_PASSWORD='your-key-password'
```

Build the signed release APK:

```sh
./gradlew :app:assembleRelease
```

The release application ID remains `com.blkfinch.pulse`. Missing release credentials stop release task configuration with a named error. Debug-only builds and tests do not require these variables. `ci/test-signing.sh` creates a short-lived self-signed keystore to verify release packaging; it is for CI verification only and is not a production key.

## Verify a signed v1-to-v2 upgrade

Use synthetic records only. The v1 commit is `29800fc41e2a9b97922b9ad736d247a1947b4e24`. Keep the same application ID and signing key for both APKs.

1. Set the four release environment variables above, then check out v1 and build its unsigned release APK:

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

3. Open v1 and create synthetic check-ins, an event type and linked event occurrences, and non-default reminder settings. Close and reopen the app to confirm the v1 data is persisted.
4. Check out the v2 revision and build with the same signing variables and keystore:

   ```sh
   git checkout implement/1.6-signed-upgrade
   ./gradlew :app:assembleRelease
   adb install -r app/build/outputs/apk/release/app-release.apk
   ```

5. Reopen Pulse and verify the original IDs, timestamps, ratings, event-to-type links and settings survived the in-place update. Run the migration test on a device or emulator:

   ```sh
   ./gradlew :app:connectedDebugAndroidTest --tests com.blkfinch.pulse.data.DatabaseMigrationTest
   ```

   The migration test itself seeds the v1 schema with synthetic rows, upgrades it to v2, checks those values, and confirms the composite index through `EXPLAIN QUERY PLAN`.
