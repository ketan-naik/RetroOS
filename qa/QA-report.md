# RetroOS 1.0.0 — QA and release gates

## Executed evidence

| Suite | Passed | Failed | Type |
|---|---:|---:|---|
| Detox | 48 | 0 | Extracted actual methods with JVM Android fakes and real OfflineCore |
| Keyboard | 14 | 0 | Extracted actual press method with fake input connection |
| OfflineCore | 33 | 0 | Pure Kotlin compiled and executed |
| Total | 95 | 0 | Not full app code coverage |

Four static checks passed (XML parse, permission/dependency review, backup marker, keyboard logging pattern scan). Kotlin compiler PSI parser found no syntax errors. Simulated aapt allowlist accepted permitted sample and rejected an INTERNET sample. The initial expanded harness accidentally extracted duplicated methods and could not compile; corrected extraction and reran successfully. The 95 tests do not include the static/parser/gate checks. Exact captured outputs are in this directory. No actual Android APK, Android lint, device install, resource build, or Android type resolution has been executed here.

## Changes from v0.2

- Kept original five bug regression cases passing, plus other existing edge cases.
- Added schedule enforcement and shared budgets; tested inclusive/exclusive boundaries, overnight ownership, day masks, schedule starting during a delay, grouped limits and unavailable data fallback.
- Added core logic for timers, calendar, money parsing/formatting and game outcome; Android UI integration still untested.
- Retained no INTERNET permission, no third-party tracking SDK, optional usage access, backup exclusion. Added exact APK requested-permission allowlist to the CI pipeline; must run on real build.
- Added system dialer shortcut in focus for safety. Native app replacements requiring further permissions deliberately not included; external shortcuts are not enforced by the detox rules.

## Release gate checklist (all pending unless marked)

| Gate | Required test |
|---|---|
| JVM and mock tests | PASS 95/95 |
| Source syntax/XML and static checks | PASS; not equivalent to full build |
| Gradle assemble, Android Lint | Run supplied CI or local commands. Resolve all build errors, review warnings; no release until successful. |
| APK signing and manifest | Verify apksigner, SHA-256, exact permission list and dependency report. Review merged manifest and inspect APK code. Stable private release signing key. |
| Install / launcher | Android 9 if available, Android 15+ and Samsung S25 Ultra. Verify home role, default launcher restoration, app list refresh, search, pin/hide, navigation, rotation, dark/light palettes, font scale and accessibility. |
| Keyboard | Test QWERTY, number/symbol fields, password fields, editor actions, Unicode, delete, keyboard switch, no logging/persistence, disable keyboard safely. Keep stock keyboard enabled. |
| Focus | Verify start/cancel, deadline, system dialer access, allowed apps, reboot behaviour, clock changes and process death. Confirm bypass limitations. Do not place a test emergency call. |
| Mindful access | Check all delay/limit/cooldown and allowlist behaviours on installed app, midnight transition, rule deletion, multiple apps, denied/revoked Usage Access, unavailable data. |
| Schedule | Test work/bedtime, custom start/end/day selection, overnight day transitions, DST/time-zone changes, active schedule status, allowlist scope and recheck at confirmation. |
| Utilities | Test tasks, notes, events, expense add/delete/validation, game, timer across navigation/rotation, keypad confirmation and each external shortcut (handler availability varies). |
| Privacy | Confirm only expected permissions, no direct network traffic while exercising launcher/keyboard/usage/utilities, inspect storage/logcat for typed text and private data, verify erase and backup exclusion, confirm Usage Access off by default. |
| Performance | Measure launch latency, RAM, CPU and battery while foreground and background on real devices. No claims yet. |
| Banking/critical apps | Confirm stock app functionality, notifications, authentication, payment apps, work profile and keyboard fallback. Do not assume compatibility. |

## Release decision

Source build candidate only. The user requested a complete v1.0 to build; this package prioritizes the offline launcher, keyboard, safe launcher-only detox and local utilities. Strict device-wide locking, notification interception, direct social app modification, full replacements of all system apps and many advanced features remain deferred. Full Android compilation and runtime tests are mandatory before naming this a stable production release. Android SDK unavailable and SDK download failed DNS resolution in the execution environment. No APK is included.
