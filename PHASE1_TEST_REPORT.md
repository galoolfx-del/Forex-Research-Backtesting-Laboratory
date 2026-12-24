# Tests
No Gradle task was executed: this environment has no Gradle, Kotlin compiler, Android SDK or network.
`./gradlew test`, `assembleDebug`, `connectedDebugAndroidTest`: not executable here (no wrapper JAR, Gradle, SDK or emulator). The CI workflow has not been run either.
Written, NOT RUN: CandleTest, GuardedTest, PriceTest, FileStoreTest, RepositoryTest, UiTest.
