# Verify (JDK 17, Android SDK 35, Gradle 8.9, an Android device)
Run in this project folder. The version 1 schema comes from the version 1 source; never write it by hand.

    git clone https://github.com/galoolfx-del/Forex-Research-Backtesting-Laboratory ../v1
    git -C ../v1 checkout 39940930c45631655d3f500b0c675f242ba97f19
    gradle -p ../v1 :core:data:kspDebugKotlin
    mkdir -p core/data/schemas/com.forexlab.data.LabDatabase
    cp ../v1/core/data/schemas/com.forexlab.data.LabDatabase/1.json core/data/schemas/com.forexlab.data.LabDatabase/
    gradle wrapper --gradle-version 8.9
    ./gradlew test lintDebug assembleDebug
    ./gradlew connectedDebugAndroidTest

Keep the generated 1.json and 2.json. Test on spare app data first.

## Migration checks
MigrationTest covers valid rows, invalid rows, the duplicate-key rule, and rollback then retry. It needs the generated 1.json.

    ./gradlew :core:data:connectedDebugAndroidTest

After upgrading real data, rows listed in import_issue with jobId = 0 were not migrated; they remain in candles_m1.
Current status: compiled: no; unit-tested: no; device-tested: no. Only SQL statements were checked in desktop SQLite.
