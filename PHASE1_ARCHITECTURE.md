# Architecture
`:app` (UI, navigation, DI, WorkManager) -> `:core:data` (Room, files) -> `:core:common` (model, price, errors).

- DI: `AppContainer`, owned by `LabApp`, lives as long as the process.
- Database: `candles_m1`, key (symbol, openTime UTC ms). Version 1; later versions add to `MIGRATIONS`. A list upsert is one transaction.
- Files: confined to `filesDir/lab`; temp file, sync, atomic rename. The directory itself is not synced, so power loss can undo a recent rename.
- Price: Long x 100000. Covers 5-decimal pairs, 3-decimal JPY pairs and 2 to 3 decimal metals. A source with a real 6th decimal is rejected by `parsePrice`; changing scale later needs a data migration.
