# Game Library

A calm, game-like Android app for your Steam library: collectible cards for every game you own, an explorable world of genres with fog that lifts as you play, a spin-the-wheel picker, quests, trophies and levels, and gentle nudges like **Just 15 minutes**. No streaks, no guilt, nothing red.

**Install:** open the [Releases page](https://github.com/EmotionalLeaves/Charger/releases) on your phone and tap the newest `.apk`. After that the app updates itself.

Built with Kotlin + Jetpack Compose. Every push to `main` runs the unit tests, builds an APK signed with the same key as every earlier version, checks the certificate, and publishes a release.

Privacy: everything stays on the phone. The Steam API key is only ever sent to `api.steampowered.com`; the optional Steam store sign-in (for owned DLC) only to `store.steampowered.com`.
