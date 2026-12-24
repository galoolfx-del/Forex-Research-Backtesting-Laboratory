# Handoff
Needs JDK 17, Android SDK 35, Gradle 8.9+, and network for the first dependency download.

    gradle wrapper --gradle-version 8.9
    ./gradlew test assembleDebug
    ./gradlew connectedDebugAndroidTest   # device or emulator

Then commit the wrapper files and `core/data/schemas/`. Dependency versions are pinned from memory.

## Verify with GitHub Actions (no local Android setup)
1. Unzip and push the folder's contents, including `.github`, to a new private repository.
2. Open the Actions tab and the `verify` run.
3. Download `build-output`: debug APK, Gradle Wrapper and Room schema. Commit the wrapper and schema.

## Open locally
Android Studio > Open > this folder, sync, select `app`, Run.
