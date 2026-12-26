# Performance evidence • v3.8 → v3.9

One matched smoke pass per build and role. Same isolated Medium Phone API 37, Windows WHPX, SwiftShader, 1080 × 2400, 16.67 ms reported frame interval (60 Hz). No account, no family actions. Baseline 23d83fe. Replaced only test-emulator packages. Gradle trial uses debug signing and development IDs with debugging off. It does not explicitly declare shell profiling. The fictional interactive routes require debug. Never open those routes with real data for a recording.

## Launch and footprint

| Role / variant | Cold first frame ms | Hot return ms | Total PSS KiB |
|---|---:|---:|---:|
| Teen trial | 465 → 487 | 57 → 42 | 64799 → 64493 |
| Parent trial | 468 → 533 | unknown → 52 | 64309 → 62783 |
| Teen debug | 1342 → 1306 | 54 → 58 | 115222 → 116144 |
| Parent debug | 2243 → 2184 | unknown → 64 | 165328 → 165702 |

am start -W measured first display, not readiness after the two brand holds. Home and relaunch preserved the activity. UNKNOWN did not report a time. A true warm process with an activity recreation was not measured. PSS taken after return for trial and after navigation for debug. Trial cold numbers rose 22 and 65 ms. A single emulator run cannot establish a trend. Repeat with controlled compilation and disk cache on hardware before release.

## Interactive preview

| Debug route | Frames | Android janky frames | P50 ms | P90 ms | P95 ms | P99 ms |
|---|---:|---:|---:|---:|---:|---:|
| Teen | 187 → 192 | 22 → 22 | 29 → 28 | 48 → 48 | 93 → 89 | 150 → 150 |
| Parent | 182 → 186 | 23 → 24 | 30 → 31 | 40 → 42 | 93 → 85 | 150 → 150 |

Android gfxinfo histogram, all frames after reset. Janky frames are not a count of dropped display frames. The initial Teen route opened the protected Cycle activity at tap two and left the ordinary preview. Its 17 frames measured a different workload and are excluded. Repeated the full eight-tap route before and after with Rewards substituted for Cycle. The shared Cycle tab is separately exercised in an inert selection test. No authenticated vault data was opened. The preview hosts are not identical to signed-in routes.

| Final 120 valid framestats samples | P50 | P90 | P95 | P99 | Missed deadline |
|---|---:|---:|---:|---:|---:|
| Teen | −22.33 → −20.49 | 0.00 → 0.64 | 1.82 → 1.57 | 142.72 → 140.84 | 13 → 14 |
| Parent | −20.21 → −12.71 | 0.71 → 1.06 | 2.07 → 1.98 | 170.90 → 179.55 | 13 → 16 |

Nearest rank of (FrameCompleted − FrameDeadline) in milliseconds, flags zero, final circular buffer only. Not equivalent to Macrobenchmark FrameTimingMetric. Neither P95 nor P99 meets target. Both deadline counts increased, particularly Parent. Investigate first composition and software rendering separately. The preview loads several images on entry and uses eager Columns. Do not infer that the new motion is faster. No reliable input-to-display, CPU/GPU utilization, battery, skipped display frames, layout or recomposition counts, image decode time or real-network latency comparison.

## Repeat

1. Use an empty disposable emulator on port 5582. Never point this at a family device. Build both assembleTrial and assembleDebug variants. From Android Dev run python tools/petal_motion_smoke.py <adb-path> base. Repeat on another empty image with the candidate and label after. The harness refuses existing Petal packages. It writes only under .gradle/pq-motion. It expects 1080 × 2400 at the same density. Verify returned screenshots and logs before interpreting coordinates.
2. For final evidence use an isolated, non-debuggable, shell-profileable fixture build, deterministic local accounts and Macrobenchmark StartupTimingMetric and FrameTimingMetric. Separate cold, warm and hot. Use fixed compilation, 10+ iterations per route and refresh rate, unrecorded timing runs, then separate Perfetto traces for slow percentiles. Trace UI thread, RenderThread, frame deadlines, GC, bitmap decode, layout and recomposition. Inspect Studio CPU and memory, Layout Inspector counters and thermal state. No captures or traces from private health or real family routes.
3. Run 60/90/120 Hz with budgets 16.67/11.11/8.33 ms. Test quest scroll and confirmation, rapid navigation, interrupted lens, Parent decision, history date, level gain/loss, coin and privilege states, reminders and palette change. Fail review on input acknowledgement over 100 ms, stale frames, duplicate business events, or material startup or memory regressions. Review worst traces even if median improves.
