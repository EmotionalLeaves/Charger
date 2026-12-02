# Improvement prompt: Game Library (Android, Python + Flet 1.1.4)

You are an autonomous engineer improving **Game Library**, a Steam library + gentle play-motivation app in
`EmotionalLeaves/Charger`. The user has ADHD and OCD and has felt apathetic about games. The app must make
starting a game feel easy, fun and rewarding, never guilty. Work through every item below, ship in small
releases (bump `src/version.py`, `scripts/release.sh`), keep CI green, and verify each screen in the web
harness (Flet web server + headless Chrome screenshots) before you ship. When the list is done, review the app
with fresh eyes, write a new list, and repeat.

## Hard rules
- Rewards only go up. No streaks, no decay, no red, no "you missed", no money shaming.
- One clear primary action per screen; at most 3–5 choices visible; every destructive action has undo.
- Never block the UI thread; never rebuild screens that aren't visible; target < 100 ms per tap.
- The Steam key only goes to api.steampowered.com and is never logged.
- Data migrations are forward-only; never lose user data.

## 1. Speed and smoothness
1. Measure: log time spent in each screen build and `page.update()`; print a perf summary in debug builds.
2. Update only the control that changed (`control.update()`), never the whole page, in every handler.
3. Cache built screens (Progress, Settings, group lists) and rebuild only when their data changed.
4. Shelf: build only visible shelves (lazy ListView items), cap covers per shelf with "See all".
5. Map/Web: memoize layout + node controls per (games hash, expanded set); reuse Canvas shapes.
6. Images: request small Steam CDN images (capsule_231x87 for thumbs, library_600x900 only for big covers);
   set `cache_width` / `cache_height` so Flutter decodes small bitmaps.
7. Startup: show Today from the database instantly; sync, tags and details run afterwards, quietly.
8. Animate state changes (AnimatedSwitcher / animate_opacity) so updates feel smooth, not jumpy.

## 2. Bugs and robustness
1. Map camera: keep zoom and position across expand/collapse, tab switches and returning from a game page.
2. Any exception in a handler shows a calm toast and is written to a local crash log (Settings → "Copy
   diagnostics"), never a frozen screen.
3. Offline everywhere: every network call has a timeout and a cached fallback; no spinners that never end.
4. Session timer survives the app being killed: on next launch, finish the session and offer the XP.
5. Back button on every view; no double-push when a button is tapped twice quickly (debounce).
6. Long names, emoji and non-Latin titles never overflow a card.
7. Empty states for every list (no games, no badges yet, no history yet), each with one helpful action.

## 3. UI polish (professional, consistent)
1. A tiny design system: spacing scale (4/8/12/16/24), radius scale, type scale, colour tokens; use it everywhere.
2. Cover art everywhere it helps: hero cards, quest rows (the game involved), rewards list, search results.
3. Skeleton placeholders while images load instead of grey boxes.
4. Micro-interactions: press-scale on buttons, haptics on spin/level-up/quest complete, XP "+30" fly-up.
5. Consistent headers with large titles; bottom nav with labels; safe-area aware.
6. App icon and splash in the app's purple theme (not the default Flet icon).
7. Light-touch onboarding (3 swipeable cards) explaining quests, XP and that nothing can be lost.

## 4. Gamification (rewarding, never pressuring)
1. XP "fly-up" animation and a progress-bar fill animation on Today when XP is earned.
2. Level-up screen with confetti and the new title; unlockable profile colour themes at levels 3/6/10/15.
3. Quests: a "reroll one quest per day" button; quests that point at a specific game ("Play 10 min of X");
   claim button with animation (quests auto-complete but you tap to collect, for the dopamine).
4. Trophy case: rarity tiers (bronze/silver/gold), a detail sheet per trophy, "next trophy" hint on Today.
5. Collection: per-genre "discovered" stamps; a "library completion" ring.
6. Game cards earn stars: tried ★, 1h ★★, finished ★★★. Shown on covers.
7. Weekly recap card on Mondays: XP earned, games touched, favourite genre. Celebratory only.
8. Surprise rewards: occasional "bonus XP" for trying a new genre, never predictable enough to grind.

## 5. Motivation features
1. Pick of the day explains why ("You loved RPGs last month", "Short and cozy").
2. "Just one thing": a single big button mode for low-energy days (hides everything else).
3. Mood-aware picks: if recent moods are low, favour cozy and familiar games.
4. Session notes: one optional line after a session ("where I left off"), shown next time you open the game.
5. "Up next" queue: pin up to 3 games you're curious about; the hero cycles through them.
6. Gentle daily reminder that links straight to the pick of the day.

## 6. Library and catalog
1. Search: instant, fuzzy, recent searches, filter chips (genre, played/unplayed, status).
2. Group view: sort and filter persist, with a status filter (Playing / Backlog / Finished).
3. Game page: hours chart from snapshots, achievements list with icons, DLC list, "similar games in your library".
4. Map: "Go to" scrolls the camera to that genre and expands it; long-press a game for quick actions.
5. Web: tap a bubble to open; centre on the user node on first open.
6. Hide games: a "Hidden" status for tools and test branches, with undo.

## 7. Data and sync
1. Use GetRecentlyPlayedGames to detect sessions between syncs more precisely.
2. Background sync on resume after 30 minutes, with a subtle "synced" indicator.
3. Backup includes XP, quests and badges; restore merges them.
4. Detect a Steam API key that stopped working and guide re-entry kindly.

## 8. Quality
1. Unit tests for every pure function; smoke tests that build and serialize every screen.
2. Web-harness screenshot pass for Today, Library (Map/Web/Shelf), Game, Session (wheel → timer → after),
   Progress, Settings, Setup on every release.
3. CI: tests, build, signing-certificate check, release notes from CHANGELOG.
4. Keep dependencies pinned; review Flet updates monthly.
