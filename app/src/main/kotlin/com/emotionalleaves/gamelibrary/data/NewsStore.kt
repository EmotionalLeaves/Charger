package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.GameView
import com.emotionalleaves.gamelibrary.domain.News
import java.time.LocalDate

/**
 * Game news storage: each game's latest developer posts (table "news", replaced on every check), when each game was
 * last checked ("news_checked"), and which posts you've already seen (setting "news_seen", the newest [News.SEEN_MAX]).
 * Everything here reads or writes the database: call it off the main thread.
 */
class NewsStore(private val db: Db) {
    private fun row(c: android.database.Cursor) =
        News.Item(c.getString(0), c.getInt(1), c.getString(2), c.getString(3), c.getLong(4), News.Kind.of(c.getString(5)), c.getString(6))

    private val cols = "gid, appid, title, url, at, kind, preview"

    /** The latest [limit] posts saved for one game, newest first. */
    fun forGame(appid: Int, limit: Int = News.PER_GAME): List<News.Item> =
        db.query("SELECT $cols FROM news WHERE appid=? ORDER BY at DESC LIMIT ?", appid, limit, row = ::row)

    /** Every saved post since [since] (unix seconds), newest first. */
    fun since(since: Long): List<News.Item> = db.query("SELECT $cols FROM news WHERE at>? ORDER BY at DESC", since, row = ::row)

    fun checkedAt(): Map<Int, Long> = db.query("SELECT appid, checked_at FROM news_checked") { it.getInt(0) to it.getLong(1) }.toMap()
    fun checkedAt(appid: Int): Long = db.long("SELECT checked_at FROM news_checked WHERE appid=?", appid)

    /** Replaces one game's saved posts with a fresh answer, and notes when it was checked. */
    fun save(appid: Int, items: List<News.Item>, now: Long = ProgressStore.now()) = db.tx {
        db.exec("DELETE FROM news WHERE appid=?", appid)
        for (i in items.filter { it.appid == appid }) db.exec("INSERT OR REPLACE INTO news(gid, appid, at, title, url, kind, preview) VALUES(?,?,?,?,?,?,?)",
            i.gid, i.appid, i.at, i.title, i.url, i.kind.key, i.preview)
        db.exec("INSERT OR REPLACE INTO news_checked(appid, checked_at) VALUES(?,?)", appid, now)
    }

    /** A check that failed still counts as a check for a while, so a game Steam can't answer isn't asked again and again. */
    fun noteTried(appid: Int, now: Long = ProgressStore.now()) {
        // Retried after six hours rather than a day: the failure was probably the network, not the game.
        db.exec("INSERT OR REPLACE INTO news_checked(appid, checked_at) VALUES(?,?)", appid, now - News.REFRESH_SECONDS + 6 * 3600)
    }

    fun seen(): Set<String> = db.strList(SEEN).toSet()

    @Synchronized   // one store per repo; two quick marks mustn't lose one
    fun markSeen(gids: Collection<String>) {
        if (gids.isEmpty()) return
        val old = db.strList(SEEN)
        if (old.containsAll(gids)) return
        db.setStrs(SEEN, (old - gids.toSet() + gids).takeLast(News.SEEN_MAX))
    }

    /** The games worth watching right now (see [News.gamesToWatch]): Up next pins and plans from today on count as planned. */
    fun watch(games: List<GameView>, plans: PlanStore, now: Long = ProgressStore.now(), today: LocalDate = LocalDate.now()): List<GameView> {
        val planned = db.intList("up_next") + runCatching { plans.items() }.getOrDefault(emptyList()).filter { !it.date.isBefore(today) }.sortedBy { it.date }.map { it.appid }
        return News.gamesToWatch(games, planned.distinct(), now)
    }

    /** What the News screen lists, newest first. */
    fun surfaced(games: List<GameView>, plans: PlanStore, now: Long = ProgressStore.now()): List<News.Surfaced> =
        News.surface(since(now - News.RECENT_DAYS * 86_400L), watch(games, plans, now), seen(), now)

    /** The one post worth a Today card, if any. */
    fun todayPick(games: List<GameView>, plans: PlanStore, now: Long = ProgressStore.now()): News.Surfaced? = News.todayPick(surfaced(games, plans, now))

    /** Old posts are forgotten (the news table only ever holds the last few per game anyway). */
    fun prune(now: Long = ProgressStore.now()) = db.exec("DELETE FROM news WHERE at < ?", now - 180 * 86_400L)

    companion object { const val SEEN = "news_seen" }
}
