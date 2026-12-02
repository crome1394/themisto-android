# Building

Needs JDK 21 and the Android SDK (platform 36).

| Task | Command |
|---|---|
| Debug build | `./gradlew :app:assembleDebug` |
| Optimized build for trying out | `./gradlew :app:assemblePreview` |
| Unit tests and lint | `./gradlew :app:testDebugUnitTest :app:lintDebug` |
| Android Auto library test | `ANDROID_SERIAL=emulator-5554 ./gradlew :app:connectedDebugAndroidTest` |

Debug and preview builds have their own app ids, so they install beside a release. Run the library test
on an emulator only: it adds a feed, and Gradle uninstalls the debug app afterwards.

## Release

Keep the key outside the repository, with a backup. Set `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`, then
`./gradlew :app:assembleRelease`. Always use the same key: Android only updates an app signed with the
key it was installed with. Commit and tag first, so the build matches its source.

## Database changes

Schemas are in `app/schemas`. For every change, raise the version in `Db.kt` and add a migration (an
`AutoMigration` covers added columns with a default). Without one the app can't open an existing
database. Test by installing the previous build, adding a feed, then installing the new one.
