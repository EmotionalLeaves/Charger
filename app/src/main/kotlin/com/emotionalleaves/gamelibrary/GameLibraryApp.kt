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
    lateinit var updater: Updater
        private set

    override fun onCreate() {
        super.onCreate()
        // The first (Python) app's database comes along on the first launch: nothing is lost in the move.
        val imported = Db.importLegacy(this)
        repo = Repo(Db(this))
        if (imported) repo.db.set("imported_v1", true)
        updater = Updater(this, BuildConfig.VERSION_NAME, BuildConfig.UPDATE_REPO)
        Notifier.channels(this)
    }

    /** Cover art cache: decoded small, kept on disk so the library loads instantly next time. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("covers")).maxSizeBytes(150L * 1024 * 1024).build() }
        .crossfade(true)
        .build()
}
