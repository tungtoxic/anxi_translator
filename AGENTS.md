# AGENTS.md — Instructions for coding agents

## Project context
Read `PROJECT_SPEC.md` in full before coding. This is a PRM393 Flutter project using a native-first hybrid architecture, Android 14+ (minSdk 34), Dart + Kotlin. The user codes in Android Studio and uses coding agents for implementation. Product goal: English-to-Vietnamese online AI screen translation, prioritizing novels, with pass-through inline overlay and real-time visual tracking. No marketing work.

## Non-negotiable constraints
- Keep Flutter as a real functional UI/configuration/state layer; keep capture, OCR, CV/tracking, translation pipeline and native overlays in Kotlin. Do not replace the project with a Kotlin-only app or move high-frequency frames through channels.
- Keep three modes (Full Screen manual, Region manual/auto, Live Overlay automatic) and two display types (Inline Basic default, Floating Window). See exact mode semantics in spec.
- Real-time tracking of already translated text during motion and touch-through are core requirements. Do not silently simplify to static screenshot translation or hide-all-during-scroll. Hide only untrustworthy stale blocks; reflow requires reacquisition.
- Use Android public APIs, user consent, foreground service and OS security constraints. Do not bypass secure content, overlay protections, or inject touches. Do not use root, hooks or AccessibilityService as a workaround.
- No secrets in source, APK shared production credentials, or logs. OCR locally; send only necessary text/context to AI. Respect Stop and capture revocation.
- No scope expansion (accounts, payments, offline, other languages, iOS, adaptive rendering) unless user approves.

## Working procedure
1. Inspect actual repository, existing AGENTS instructions, `git status`, Flutter/Android configuration and toolchain. Preserve unrelated user changes. If project is missing, initialize Flutter Android/Kotlin only after confirming the working directory and absence of existing app. Use current namespace/package, do not rename existing repo automatically.
2. Read `docs/DECISIONS.md` and `docs/POC_RESULTS.md` if present. Identify current milestone from actual code/evidence. Work on **one milestone at a time**; never implement the entire product from scratch in a single pass.
3. Present a short plan and expected changed files. Implement smallest testable vertical slice. Keep APIs modular, explicit errors, structured concurrency, resource cleanup. Add meaningful tests. Do not add dependencies before verifying compatibility, license, ABI and actual need.
4. Run applicable format/analyze/test/build commands from repo root when environment permits: `dart format` on changed Dart files, `flutter analyze`, `flutter test`, `flutter build apk --debug` (or relevant Gradle tasks), `flutter devices`/`flutter run` for actual emulator if available. Do not claim command success without actual output. Do not run destructive clean/wipe/reset or unrelated upgrades by default.
5. Record results: changed files, commands and outcomes, tests PASS/FAIL/UNVERIFIED, blockers, assumptions, exact manual steps in Android Studio. If no connected emulator/physical device, mark tests UNVERIFIED; provide manual verification steps instead of inventing results.
6. Update `docs/POC_RESULTS.md` or `docs/TEST_PLAN.md` as applicable. Ask for user verification before moving to a dependent milestone if hardware proof is missing. Keep `PROJECT_SPEC.md` as baseline; record proposed deviations separately and obtain user approval before changing core requirements.

## Gate order
P0 initialization/Flutter–Kotlin channel -> P1 touch-through overlay -> P2 clean screen capture -> P3 tracking -> P4 OCR -> P5 translation/context -> P6 modes/rendering -> P7 Flutter UI -> P8 integration/benchmark/release.

P1/P2/P3 are risk gates. If they fail, diagnose before downstream work. Fake text/provider is fine for explicitly labeled tests, never a substitute for real AI or actual cross-app demo. Stop at the requested phase; do not assume permission to implement future phases.

## Initial task (when no phase has been completed)
Implement **P0 only**. Inspect or create the Flutter Android Kotlin project, set minSdk 34, keep SDK/dependency versions compatible, set up a small Flutter screen and native bridge for real Android release/API and state, add smoke tests where possible. Document Android Studio run steps and output. No overlay/capture/OpenCV/AI yet. Report which prerequisites were verified and wait for user to confirm the actual emulator result if unavailable.
