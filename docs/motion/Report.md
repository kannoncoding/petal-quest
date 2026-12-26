# Petal Quest 3.9 • interaction engineering review

Development branch feature/petal-motion from 23d83fe. Family Trial evaluation only. No backend change, production deployment, remote push, phone installation or changes to scoring, rewards, family permissions, encryption, health sharing, or notifications.

[Skill register](Skills.md) · [Compose inventory](Inventory.md) · [Interaction standards](Standards.md) · [Measurements](Performance.md)

## Audit and disposition

Source review by flow. The inventory indexes composable entry points, not an assertion of complete interactive coverage. No confirmed P0 in tested flows. Severity expresses impact, not exploitability. Effort and regression risk are low, medium or high. Each row gives the original concern, implemented or proposed action, benefit and verification.

| Priority / surface | Finding and disposition | Guide | Effort / risk | Check |
|---|---|---|---|---|
| P1 Teen Cycle | API 26 autofill accessed on min 24. Guarded both calls, preserving opt-out where supported. Controls indentation corrected. No transition across vault boundaries. | Android | L/M | Lint clean of errors. API 24 and real relock still outstanding |
| P1 both, session / health | Leaving delayed content alive can disclose old data. Retain session keys and immediate replacement, skip shared elements. | Compose state | M/H | Local account and endpoint isolation passed. Physical relock and expired session during transition pending |
| P1 both, navigation | Per-frame width measurement, repeated text measurement and moving gradient allocation. Moved width to a graphics transform, cached label widths and translated a cached halo. | Google / Banes | M/M | Clock selection and preview timings. P95 deadline target missed |
| P1 both, verification | Core UI exposed unversioned Compose foundation to verification consumers. Exported existing BOM, same versions. | Compose expert | L/M | Full debug unit task resolves |
| P2 both, brand | Mandatory timed holds delayed access. Added an accessible skip action while keeping artwork and saved stage. | Mobile design | L/L | Cold launches recorded. First-frame time excludes artwork holds |
| P2 Teen Home / Quests | Tab switch reset scroll. Added owner-scoped in-memory positions. Pending and confirmed previously read as plain text and abrupt bars. Added tinted status badges and segmented progress. | State / expressive | M/M | Task status, optional order and score privacy tests. Rotation scroll restoration not implemented |
| P2 Teen levels | Static progress, no distinct new peak. Added checked objectives, animated fills and locally remembered personal-best emphasis after a successful level read. First observation, loss, equal best and reconquest stay quiet. | Choreograph | M/M | Four peak tests. Best marker is local to one installation. No new reward issued |
| P3 Teen character / companion | Static state swap. Brief glow for upward current-day changes, no pose interpolation. Dog frames retained. | Review animations | L/L | Sprite-selection unit tests, visual Home comparison. No new assets needed |
| P2 Parent review | Position-based row identity after pending reorder. Stable occurrence keys and set lookup, 2×2 press response with unchanged confirmation. | Component design | M/M | Four outcomes, disabled inputs and publication eligibility. Live race pending |
| P2 Parent history / adjustments | Scroll reset when navigating. Per-section retention. Date-filtered totals and deductions preserved. No outgoing-day animation. | State / effects | M/M | Date, carousel, timestamp and deduction tests. Live correction pending |
| P2 both rewards / phone | Weak press acknowledgement. Privileges now use interactive cards. Coins emphasize increases without rolling numbers. Phone streak bar moves separately from server status. | Expressive | M/M | Phone and rewards model tests. Remote early unlock, frozen override and redemption pending |
| P2 both settings / reminders | Palette selection feedback and shared action buttons lacked common press treatment. Use one interaction source. Keep group structure, deletion dialogs and scheduling. | Focus / mobile | L/L | Palette selection semantics and local reminder tests. Manual keyboard and TalkBack review pending |
| P2 both sync / empty states | Distinguish queued, reviewing and confirmed. Kept refresh/error labels, local retry IDs and existing stale guards. No callback authorizes an action. | Android QA | M/H | Synthetic persistence suite. Authenticated device pair still needed |
| P3 Parent adventure | Abrupt objective changes. Animate the current fraction and keep numbers readable. | Compose animations | L/L | Local model tests. No celebration on Parent |

## Verification

138 JVM tests passed (Teen 35, Parent 30, network 2, reminders 13, sync 24, UI 34). 36 instrumentation tests passed on API 37 (Teen 18, Parent 8, isolated verification 10). Ten new tests cover peak policy, timed reversal, five-tab interruption, 26 role/palette/mode combinations at 1.6× text with a shared tab fixture, disabled cards, review gates and Parent preview navigation. Three repeat checks also passed at 900×1700, 1.3× text and animator scale zero. These validate selection and reachability, not every palette contrast or pixel. Android lint for both apps reported 0 errors, Teen 51 warnings and 1 hint, Parent 22 warnings. Warnings include dependency updates, resources and KTX suggestions. The flagged health singleton stores applicationContext. No warnings were suppressed.

Offline queue canonical payload and stable IDs, reopening cache, invalidating old handles, token refresh, corruption recovery and rejecting health fields in the queue were verified locally. Reconnect through a real server, Parent approval propagation, competing parents, redemption on another device, level change while closed, correction, full process death during transfer and expiry mid-animation were not reproduced end to end. No live verification calls were made. Existing data and operations remain authoritative.

## Quality assessment

| Dimension | Assessment |
|---|---|
| Visual sophistication | Existing character, typography, gradient and artwork composition retained in previews. No external assets added. |
| Responsiveness | Press and disabled semantics verified. Physical latency unknown. |
| Motion consistency | Shared lens, press, progress, accent and brand tokens. Some screens still use platform defaults. |
| Navigation continuity | Five tab selection verified. No new predictive Back choreography or durable scroll restoration. |
| Gestures | Native scrolling retained. Velocity and cancellation under device load unmeasured. |
| Character | Current-day illumination, no deformation. Real state changes need family trial feedback. |
| Gamification | Goal fractions and personal-best indication improved. No math changes. |
| Reward satisfaction | Faster acknowledgement and stable values. Subjective usefulness untested. |
| Emotional design | Quiet losses and no punitive vibration. No participant evaluation. |
| Parent efficiency | Stable row identity and four-action access. No timed real review study. |
| Rendering | Mixed emulator results. Deadline targets not met. |
| Accessibility | Label semantics, large text and zero-motion smoke passed. TalkBack, switch access, contrast, keyboard and display scaling need a fuller audit. |
| Privacy | No new outgoing-content transitions. Local isolation tested, real vault and multi-device validation pending. |
| Maintainability | Shared module and test fixtures, existing dependency versions retained. |
| Platform integration | Native Compose and platform haptics. Hardware response unverified. |
| Overall | A development candidate. No claim of production readiness or measured premium-device parity. |

## Artifacts

Family Trial v3.9, existing signing certificate verified against v3.8. Teen petalquest.teen.dev (39) and Parent petalquest.parent.dev (44). Original app files remain in place. Local evidence under Family Trial/Motion QA 3.9. Synthetic captures are debug previews. Raw profiler files stay in .gradle/pq-motion. Perfetto traces were captured for rapid tab changes on both apps, not analyzed for causal attribution.

## Source manifest

- [.gitignore](../../.gitignore)
- [README.md](../../README.md)
- [app/build.gradle.kts](../../app/build.gradle.kts)
- [app/src/androidTest/java/com/example/petalquest/PetalMotionTest.kt](../../app/src/androidTest/java/com/example/petalquest/PetalMotionTest.kt)
- [app/src/main/java/com/example/petalquest/BrandLaunchScreen.kt](../../app/src/main/java/com/example/petalquest/BrandLaunchScreen.kt)
- [app/src/main/java/com/example/petalquest/ConfirmedMascot.kt](../../app/src/main/java/com/example/petalquest/ConfirmedMascot.kt)
- [app/src/main/java/com/example/petalquest/TeenDesignPreview.kt](../../app/src/main/java/com/example/petalquest/TeenDesignPreview.kt)
- [app/src/main/java/com/example/petalquest/TeenLevel.kt](../../app/src/main/java/com/example/petalquest/TeenLevel.kt)
- [app/src/main/java/com/example/petalquest/TeenLevelPanel.kt](../../app/src/main/java/com/example/petalquest/TeenLevelPanel.kt)
- [app/src/main/java/com/example/petalquest/TeenQuestPresentation.kt](../../app/src/main/java/com/example/petalquest/TeenQuestPresentation.kt)
- [app/src/main/java/com/example/petalquest/TeenQuestScreen.kt](../../app/src/main/java/com/example/petalquest/TeenQuestScreen.kt)
- [app/src/main/java/com/example/petalquest/TeenRewardsScreen.kt](../../app/src/main/java/com/example/petalquest/TeenRewardsScreen.kt)
- [app/src/main/java/com/example/petalquest/health/PrivateCycleActivity.kt](../../app/src/main/java/com/example/petalquest/health/PrivateCycleActivity.kt)
- [app/src/test/java/com/example/petalquest/PeakFeedbackTest.kt](../../app/src/test/java/com/example/petalquest/PeakFeedbackTest.kt)
- [core/ui/build.gradle.kts](../../core/ui/build.gradle.kts)
- [core/ui/src/main/java/com/petalquest/core/ui/AppearanceSettings.kt](../../core/ui/src/main/java/com/petalquest/core/ui/AppearanceSettings.kt)
- [core/ui/src/main/java/com/petalquest/core/ui/LiquidGlass.kt](../../core/ui/src/main/java/com/petalquest/core/ui/LiquidGlass.kt)
- [core/ui/src/main/java/com/petalquest/core/ui/PetalCoinBalance.kt](../../core/ui/src/main/java/com/petalquest/core/ui/PetalCoinBalance.kt)
- [core/ui/src/main/java/com/petalquest/core/ui/PetalDesign.kt](../../core/ui/src/main/java/com/petalquest/core/ui/PetalDesign.kt)
- [core/ui/src/main/java/com/petalquest/core/ui/PetalMotion.kt](../../core/ui/src/main/java/com/petalquest/core/ui/PetalMotion.kt)
- [core/ui/src/main/java/com/petalquest/core/ui/PhoneAccessCard.kt](../../core/ui/src/main/java/com/petalquest/core/ui/PhoneAccessCard.kt)
- [parent/build.gradle.kts](../../parent/build.gradle.kts)
- [parent/src/androidTest/java/com/petalquest/parent/ParentMotionTest.kt](../../parent/src/androidTest/java/com/petalquest/parent/ParentMotionTest.kt)
- [parent/src/main/java/com/petalquest/parent/ParentAdventureLevels.kt](../../parent/src/main/java/com/petalquest/parent/ParentAdventureLevels.kt)
- [parent/src/main/java/com/petalquest/parent/ParentBrandLaunchScreen.kt](../../parent/src/main/java/com/petalquest/parent/ParentBrandLaunchScreen.kt)
- [parent/src/main/java/com/petalquest/parent/ParentDashboard.kt](../../parent/src/main/java/com/petalquest/parent/ParentDashboard.kt)
- [parent/src/main/java/com/petalquest/parent/ParentRewardsScreen.kt](../../parent/src/main/java/com/petalquest/parent/ParentRewardsScreen.kt)
- [tools/petal_motion_smoke.py](../../tools/petal_motion_smoke.py)

Trial SHA-256


- Petal-Quest-Teen-v3.9.apk 438ac595acc2805de8685cc0c94d207d52d895880b0fcd6a1d11dab69c017108
- Petal-Quest-Parent-v3.9.apk 9cc5c3835b0eced4b6fc93c5c3b859830d49d870e0c342e2357b19ca8b0b4e7a
