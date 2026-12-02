# Improvement prompt, round 2: Game Library

Same rules as round 1 (rewards only go up, nothing red or guilt-based, at most 3–5 choices per screen, undo on
destructive actions, the Steam key goes only to Steam, forward-only migrations). Ship small releases and check
every screen in the web harness before pushing.

## A. Feel (juice)
1. Animated XP bar: when XP is earned, the level bar fills smoothly and a "+N XP" chip floats up and fades out.
2. Optional sound effects (spin tick, landing chime, level-up fanfare, quest claim). Quiet and short, with a
   switch in Settings. Off when the phone is on silent, where detectable.
3. Press feedback on every big button: a quick scale-down (0.96) and a light haptic.
4. Skeleton shimmer while cover art loads, instead of flat placeholder boxes.
5. A spin tick sound and haptic per slice while the wheel slows down.

## B. Flow
1. "Session running" pill on Today and Library while a timer is active; tap it to go back to the timer.
2. Returning from Steam after the timer has ended jumps straight to the claim screen.
3. One-tap "Play again" on the after-session screen for the same game.
4. Quests that point at real games: "Play 10 min of <pick>", "Try <untouched game>", with cover art in the row.
5. Spin wheel options: "Spin backlog only" and "Spin Up next" chips above the wheel.

## C. Identity and sharing
1. Profile card (avatar, level, title, trophies, top genres) with a Share button that sends an image.
2. Trophy showcase: choose 3 favourite trophies to show on the profile card.
3. Titles you can equip from unlocked levels (not only the current one).

## D. Library
1. Map: game nodes show their collection stars; long-press opens quick actions (pin, status).
2. Shelf: a "Continue" shelf at the top (Playing + recently played), then "Up next", then genres.
3. Group view: a compact list mode with playtime bars.
4. Memoize Map/Web layouts; rebuild only when games or expanded genres change.

## E. Calm and wellbeing
1. Gentle stop nudge at 90 minutes of continuous session time ("Nice long session! Water break?"). Optional.
2. Mood graph on Progress: a simple line of the last 20 check-ins, with no judgement words.
3. "Quiet hours": no notifications at night (default 22:00–08:00).

## F. Robustness
1. Retry with backoff for Steam calls; never more than one sync at a time.
2. Unit tests for quest swap, lucky bonus odds, theme unlocks and reward chaining.
3. A UI smoke test that runs every screen under every theme.
