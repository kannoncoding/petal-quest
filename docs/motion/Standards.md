# Petal Quest interaction standards

Keep the original palette, artwork, font hierarchy and role boundaries. Design for one focal point. A teen sees an objective, its current state and the next action. A parent sees the pending decision and consequence first. Give destructive or sensitive decisions an explicit, cancellable confirmation. Avoid flashing, mandatory celebrations and punitive feedback.

## Shared vocabulary

See core/ui/src/main/java/com/petalquest/core/ui/PetalMotion.kt. All times below are milliseconds at system scale 1. Material defaults remain in use for platform dialogs and controls.

| Intent | Timing | Behavior |
|---|---:|---|
| Touch / release | 80 / 155 | Shared interaction source, scale .975 then 1. Keep hit testing and native disabled semantics. |
| Selection / status | 180 / 210 | Selected tab icon 1.11. Tint the badge fill only. Update text immediately. |
| Expansion | 240 | Reserved for non-sensitive content. Never retain protected content for an exit. |
| Arrival | 280 | Current screen only, 8 dp to rest, alpha .88 to 1. No outgoing snapshot. |
| Lens | 380 | FastOutSlowIn, same state for rim, halo and selection. Interrupt from the current visual value. Scroll the group to reveal the target. |
| Score / coins | 460 | Interpolate fills in draw. Show the authoritative number instantly. Accent an increase, never invent an intermediate balance. |
| Evolution | 680 | Brief light behind the current Teen portrait only. The art itself is always Fit, stationary and unfiltered. |
| Personal best | 1200 | Inline emphasis in an already dismissible level dialog. Keep normal visit rules. No extra popup. |
| Companion / brand | 125 per frame / 2000 per logo | Keep the existing companion reduced-motion setting. Both brand stages can be skipped. |

Use the system duration scale. At zero, the target is sufficient. No animation should gate an action or perform a transaction. Respect system haptic settings via View.performHapticFeedback. Use CLOCK_TICK only on a changed navigation selection. No health, sync, failure or penalty vibrations. Retain native drag/fling and standard Back routing. For future direct manipulation use finger displacement while dragging, platform touch slop, release velocity, and a critically damped spring (1.0, 900) only if needed. Avoid idle looping, artificial delays, custom swipe-only affordances and generic shared-element overlays.

## Compose examples

    val source = remember { MutableInteractionSource() }
    Button(onClick = confirm, enabled = canAct, interactionSource = source,
        modifier = Modifier.heightIn(min = 48.dp).petalPress(source, canAct)) { Text(label) }

    val display = petalProgress(requirement.fraction)
    LinearProgressIndicator(progress = { display.value })
    PetalTrack(confirmed = confirmedScore, pending = submittedScore)

Keep state scoped to account, family, date and entity. Use stable occurrence IDs. Keep score, coins, XP, level, cosmetics, projected and finalized values separate. Never announce an offline enqueue as approval. Display stale and failure messages even if animations are off. Keep the nine sprite rules, crying precedence and existing threshold above 90. PQ-019 applies 30% opacity, 78% brightness and 85% saturation to the sprite background only. The full-screen flower asset has its own filter. Do not animate historical thumbnails as daily gains.

## Review gate

Check short and long labels, 48 dp targets, keyboard traversal, focus return, contrast and TalkBack in light/dark and every palette. Use localized dates and maintain the Costa Rica clock. Make all state understandable in text. Do not add custom haptics or transitions in Cycle. Drop protected content synchronously on relock. Never capture the vault or a real session. Exercise cancellation, rapid selection, zero animation, process restart, account switching, revoked sessions, duplicate receipts, conflicting parents and corrections. Require semantic clock tests, both builds, lint, synthetic storage checks and the [performance protocol](Performance.md). Keep offline evidence separate from live delivery evidence.
