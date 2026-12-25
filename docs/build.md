# Build & install (reproducible)

Prereqs: JDK 17+ (tested Temurin 21), Android SDK with platform-34,
`sdk.dir` in `local.properties` (untracked; never commit).

```sh
./gradlew build                  # all tests + APKs
./gradlew :core:engine:test      # engine tests only
./gradlew :transport:sms:assembleRelease   # transport AAR (sms-release.aar)
./gradlew :sdk:binder:assembleRelease      # binder AAR (binder-release.aar)
sh transport/probe/compile-probe.sh   # probe compile-check vs android.jar
```

Android-library modules (`transport:sms`, `sdk:binder`) publish
AARs for embedders; pure-JVM modules (`core/*`, `sdk:api`) are
plain jars. No `ANDROID_SDK` env hack needed anymore.

Outputs: `app/build/outputs/apk/debug/app-debug.apk` (Messenger),
`samples/basic/build/outputs/apk/debug/basic-debug.apk` (sample).

Install (lab machine with adb; device run needs explicit approval):
```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Then open the app and grant the default-SMS role in-app. The app sends
nothing on its own. Changing the default SMS app, sending messages, or
provisioning RCS always requires explicit approval first.
