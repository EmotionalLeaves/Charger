package com.emotionalleaves.gamelibrary

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.emotionalleaves.gamelibrary.data.Db
import com.emotionalleaves.gamelibrary.data.Repo
import com.emotionalleaves.gamelibrary.notify.Notifier
import com.emotionalleaves.gamelibrary.update.Updater

class GameLibraryApp : Application(), SingletonImageLoader.Factory {
    lateinit var repo: Repo
        private set
    /** Made on first use (or by the warm-up below): its HTTP client sets up TLS, which is slow on the main thread. */
    val updater: Updater by lazy { Updater(this, BuildConfig.VERSION_NAME, BuildConfig.UPDATE_REPO) }

    override fun onCreate() {
        super.onCreate()
        // The first (Python) app's database comes along on the first launch: nothing is lost in the move.
        val imported = Db.importLegacy(this)
        // Apart from the one-time import note, nothing here touches the database: opening it (and any migrations) happens
        // on the warm-up thread while the activity is being created. Whoever needs it first simply waits for that to
        // finish (SQLiteOpenHelper locks), so nothing ever sees a half-open database.
        repo = Repo(Db(this))
        if (imported) repo.db.set("imported_v1", true)
        Notifier.channels(this)
        // The home-screen widgets follow the app's data (debounced) and catch up the moment you leave the app.
        com.emotionalleaves.gamelibrary.widget.Widgets.install(this)
        Thread({
            runCatching { repo.db.prewarm() }
            runCatching { com.emotionalleaves.gamelibrary.data.SteamClient.defaultHttp; updater }
        }, "gl-warmup").start()
    }

    /** Cover art cache: decoded small, kept on disk so the library loads instantly next time. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("covers")).maxSizeBytes(150L * 1024 * 1024).build() }
        .crossfade(true)
        .build()
}
