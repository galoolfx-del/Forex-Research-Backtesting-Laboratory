# Implementation and audit
Fixed: Room was hidden from `:app` although `LabDatabase` exposes it (likely compile error); queries now map on the IO dispatcher.
Added: exact price parsing, migration hook, file read/delete/temp cleanup, cleanup worker, theme/typography/spacing, instrumented repository and UI tests.
Final pass: CI workflow, JDK toolchain resolver, delete and temp-cleanup tests.
Last audit: light system bar icons, logged query errors, persistence and cancellation tests, wrapper properties.
