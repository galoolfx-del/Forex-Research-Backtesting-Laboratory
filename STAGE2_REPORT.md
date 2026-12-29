# Stage 2 report
**Not approved. Nothing has been compiled. Stage 3 has not started.**

## Status by level
| Function | Implemented | Statically inspected | SQL-tested | Compiled | Unit/device-tested |
|---|---|---|---|---|---|
| Parsing, exact price and volume | Yes | Yes | n/a | No | No |
| Staging, resume, recovery | Yes | Yes | No | No | No |
| Replacement authorization | Yes | Yes | Conflict query | No | No |
| Atomic commit and rollback | Yes | Yes | Merge statements | No | No |
| 1 to 2 migration | Yes | Yes | Yes | No | No |
| Aggregation and gaps | Yes | Yes | No | No | No |
| Background worker | Yes | Yes | n/a | No | No |

SQL tests used desktop SQLite, not Room or Android. No real-device test, lint, process-kill, reboot or performance run exists. Kotlin tests are written but never executed.

## Replacement
Staging stores a SHA-256 review token over every conflicting bar (old and new values). Replacing needs that token; it is recomputed inside the commit transaction. A mismatch stops the commit, stores a new token and waits for a new review. No token means existing bars are kept.

## Migration
The migration never changes or drops candles_m1. Valid rows are copied. Misaligned, out-of-range or invalid-OHLC rows are listed in import_issue with jobId 0 and stay readable in candles_m1. Room runs the migration in one transaction. No destructive fallback.

## Data-integrity risks
- Replaced values are not kept; after replacement the old bar is gone.
- No screen shows conflicts yet. Stage 3 must show conflicts() and pass the matching report()["review"].
- The legacy candles_m1 writer still exists; rows written there after migration are not copied. No screen calls it.
- A commit is one transaction per file, unmeasured on the phone.
- A file with an extremely long line could exhaust memory.

## Blockers
Android build, generated 1.json and 2.json, device tests, the EURUSD Bid/Ask CSVs, the dukascopy-node command and volume unit.
