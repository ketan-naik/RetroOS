# RetroOS 2.0.0 — release candidate

Native Kotlin Android launcher, optional Guard companion, offline keyboard and tools. Current home design and commitment model: [DESIGN-V2.md](DESIGN-V2.md). The historical V1.0 description below is retained for legacy features; current V2.0 behavior and release requirements supersede it.

GitHub Actions builds matching debug APKs, runs JVM regressions, lint and permission audits, and executes Android emulator acceptance and advanced security scenarios. The successful emulator workflow prepares unsigned release inputs. See [RELEASE.md](RELEASE.md) for local owner-controlled production signing. No release is automatically published. Debug keys may differ between runs.

## Build locally (Android Studio)

Open the extracted folder as an existing project. Use JDK 17, SDK 35, Android Gradle Plugin 8.7.3, Kotlin 2.0.21 and Gradle 8.9. Install SDK platform 35 and build-tools 35.0.0. If Android Studio needs a Gradle wrapper, run `gradle wrapper --gradle-version 8.9` with an installed Gradle distribution first (the ZIP does not include a wrapper JAR). Sync, then choose Build APK or run `./gradlew :app:assembleDebug :app:lintDebug` (`gradlew.bat` on Windows). Output: `app/build/outputs/apk/debug/app-debug.apk`. Verify the merged manifest and signature before installing. Intended min Android 9 (API 28); target Android 15 (API 35).

## What's implemented in source

- Text-first launcher, app search, pin/hide, five shared palettes (LCD green, paper, AMOLED, amber, terminal), optional default Home role.
- Offline system-wide keyboard: QWERTY, numeric, symbols, shift, delete, editor actions, keyboard switch. No T9/predictions or autocorrect. Keyboard uses in-memory input commands only; no text history.
- Timed launcher-only focus with allowlist, cancel button and system-dialer shortcut. Focus and cooldown use monotonic time during the same boot. Reboot deliberately ends both; if boot count cannot be read, process restart also ends them.
- Intentional opening delay with reason selection, per-marked-app daily opening count, usage threshold and cooldown; new shared opening and usage budgets across all marked apps. Global rules apply individually to marked apps; no separate per-app custom limit configuration.
- One configurable scheduled detox window, with work/bedtime presets, day mask, overnight handling, custom hours and allowlist-only or distracting-only restriction. Focus overrides schedule when active; schedule exemption does not remove ordinary mindful rules. Schedule checks on launcher entry, not while another app is running.
- Optional Android-reported screen time today, opt-in plus Android Usage Access. No copied usage history. Counters and cooldown timestamps are local, and separately clearable. Disable both opening limits to stop storing counts; disabling cooldown removes cooldown data. Daily limits and schedules depend on local date/time and can be changed by clock/time-zone changes.
- Offline notes, checklist, local month calendar and events, foreground visual timer/stopwatch, two-number calculator, manual CAD expense log, daily intention, two-player tic-tac-toe. Local list entries capped at 500 per list. No system calendar sync, background timer alarm, bank integration or cloud data.
- Retro keypad opens the existing Android dialer/SMS composer for confirmation. Contacts, camera, photos, files, music and browser are **external shortcuts**, not new native replacements; some devices may not have a compatible handler. They retain their own UI and privacy policies. Android notification and Do Not Disturb settings shortcuts only; no notification collection or batching.

## Privacy model

Core manifest requests only optional PACKAGE_USAGE_STATS, and explicitly removes INTERNET. No analytics, advertising, cloud SDKs, network clients, account or remote crash reporting code. No accessibility, overlay, camera, mic, contacts, SMS, location or device-owner permissions. Keyboard service requires the system BIND_INPUT_METHOD binding permission (not an app-requested permission). Usage monitoring disabled by default. Notes, events, tasks, expenses, settings and counters use private SharedPreferences; no additional app-level encryption. No cloud backup or device transfer by design; Android controls and runtime behaviour still require validation. Erase all local data in Settings. This does not clear Android's own usage history or revoke its permission; revoke Usage Access separately. The core cannot control other apps' telemetry or network activity. No guarantee of runtime zero tracking until compiled APK and device are audited.

## Important limitations

**Focus, schedules, app-opening delay and budgets only apply to launches through RetroOS.** They do not block notifications, deep links, recents, Android settings, app shortcuts, other launchers or other apps already in use. External utility shortcuts are not subject to the detox engine. This is intentionally not unbreakable OnePlus Zen Mode. No device management, root, reset, or invasive permissions. Full notification batching, Reels/Shorts blocking, website blocking, adaptive analytics, T9/autocorrect, full retro phone/SMS/contact/calendar integration, camera/gallery/music/browser replacements and additional games are deferred. Banking app compatibility is not guaranteed; keep your stock launcher and keyboard available. No performance measurements yet.

## Run tests locally

Requires Python 3, Java, and kotlinc on PATH:

```sh
python3 qa/run_mock_tests.py .
python3 qa/run_keyboard_mock_tests.py .
python3 qa/run_core_tests.py .
```

95 executed tests passed here (48 detox mock, 14 keyboard mock, 33 pure Kotlin). Four static checks and two simulated permission-gate cases also passed. The compiler's Kotlin PSI parser found no syntax errors; this does not resolve Android APIs, types or resources. See `qa/QA-report.md` and captured results. To reproduce the parser check on a Kotlin distribution with compiler classes: `kotlinc -cp "$KOTLIN_HOME/lib/kotlin-compiler.jar" qa/SyntaxCheck.kt -d /tmp/retro-syntax.jar` then `java -cp "/tmp/retro-syntax.jar:$KOTLIN_HOME/lib/*" SyntaxCheckKt .`. The build workflow runs regression tests, assembles debug APK, runs lint, exports dependency tree, verifies APK signature and uses an exact requested-permission allowlist.

## Install and test safely

Read `qa/QA-report.md` for the device checklist. First install as an ordinary app, keeping the stock Samsung launcher and keyboard. Open RetroOS Settings only when ready to request the Home role or manually enable the keyboard. Test normal text before sensitive fields; test calls/emergency access without placing a test emergency call. Revert via Android Settings > Apps > Choose default apps > Home app and Settings > General management > Keyboard list and default (Samsung menus may differ). Do not enable Usage Access until you choose to test that feature. Test on a spare device or emulator first if possible. Do not treat the APK as production-ready until all release gates pass.
