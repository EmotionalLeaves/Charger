package com.emotionalleaves.gamelibrary.data

import com.emotionalleaves.gamelibrary.domain.Genres
import com.emotionalleaves.gamelibrary.domain.Room
import java.time.LocalDate

/**
 * Database side of the companion's room (settings store only, no tables):
 * - `room_layout`: "slot=item" strings (absent = the starter room);
 * - `room_owned`: decor you've had, kept forever (so December's tree stays);
 * - `room_seen`: decor you've already looked at in Decorate (the rest is marked new);
 * - `room_wall` / `room_floor`: palette indexes; `room_lamp`: whether the lamp is on.
 */
class RoomStore(private val repo: Repo) {
    private val db get() = repo.db

    data class View(
        val layout: Map<Room.Slot, String>,
        val owned: Set<String>,
        val fresh: Set<String>,
        val wall: Int,
        val floor: Int,
        val lampOn: Boolean,
        val facts: Room.Facts,
        val topGame: String? = null,
        val topColor: Long = 0xFF8B5CF6,
        val recentGame: String? = null,
        val recentColor: Long = 0xFF22D3EE,
        val recentAppid: Int = 0,
        val games: Int = 0,
        /** A few genre colours from your library, for the book spines. */
        val books: List<Long> = emptyList(),
        val starBest: Int = 0,
    )

    fun facts(today: LocalDate = LocalDate.now()): Room.Facts {
        val gm = repo.gameMap()
        val t = repo.progress.totals(gm)
        return Room.Facts(
            level = t.level, trophies = repo.progress.earnedBadges().size, seasons = repo.journey.stamps().size,
            cards = t.uniqueCards, sessions = t.sessionsDone, achievements = t.achUnlocks,
            finished = maxOf(t.finished, gm.values.count { it.status == "Finished" }), month = today.monthValue,
        )
    }

    /** The room as it is now. Newly unlocked decor is kept for good and moves into an empty spot by itself. */
    @Synchronized
    fun view(today: LocalDate = LocalDate.now()): View {
        val f = facts(today)
        val kept = db.strList("room_owned").toSet()
        val owned = Room.owned(f, kept)
        val saved = Room.decode(db.strList("room_layout"))
        var layout = Room.resolve(saved, owned)
        val newOnes = Room.ITEMS.map { it.id }.filter { it in owned && it !in kept }
        if (newOnes.isNotEmpty()) {
            // Anything that just became yours fills an empty spot of its kind (the starter set is already in place).
            layout = Room.autoPlace(layout, newOnes)
            db.setStrs("room_owned", owned.toList())
            db.setStrs("room_layout", Room.encode(layout))
        }
        val seen = db.strList("room_seen").toSet()
        val games = repo.gameMap().values
        val top = games.maxByOrNull { it.playtime }?.takeIf { it.playtime > 0 }
        val recent = games.filter { it.lastPlayed > 0 }.maxByOrNull { it.lastPlayed }
        return View(
            layout = layout, owned = owned,
            fresh = owned.filter { it !in seen && Room.BY_ID[it]?.unlock != Room.Unlock.Start }.toSet(),
            wall = db.int("room_wall", 0).coerceIn(0, Room.WALLS.lastIndex),
            floor = db.int("room_floor", 0).coerceIn(0, Room.FLOORS.lastIndex),
            lampOn = db.bool("room_lamp", true), facts = f,
            topGame = top?.name, topColor = top?.let { Genres.color(it.group) } ?: 0xFF8B5CF6,
            recentGame = recent?.name, recentColor = recent?.let { Genres.color(it.group) } ?: 0xFF22D3EE, recentAppid = recent?.appid ?: 0,
            games = games.size,
            books = games.groupingBy { it.group }.eachCount().entries.sortedByDescending { it.value }.take(6).map { Genres.color(it.key) },
            starBest = db.int("starcatch_best", 0),
        )
    }

    /** Puts an item in a slot (or empties it with null). Only decor you own goes in. */
    @Synchronized
    fun place(slot: Room.Slot, id: String?) {
        val owned = Room.owned(facts(), db.strList("room_owned").toSet())
        if (id != null && id !in owned) return
        val now = Room.resolve(Room.decode(db.strList("room_layout")), owned)
        db.setStrs("room_layout", Room.encode(Room.place(now, slot, id)))
        repo.bump()
    }

    fun setWall(i: Int) { db.set("room_wall", i.coerceIn(0, Room.WALLS.lastIndex)); repo.bump() }
    fun setFloor(i: Int) { db.set("room_floor", i.coerceIn(0, Room.FLOORS.lastIndex)); repo.bump() }
    fun setLamp(on: Boolean) { db.set("room_lamp", on); repo.bump() }

    /** Everything you own has been looked at: no more "new" dots. */
    fun markSeen() { db.setStrs("room_seen", Room.owned(facts(), db.strList("room_owned").toSet()).toList()) }
}
