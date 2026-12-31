package com.joeysretro.joey64.controls

import android.content.Context
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File

/**
 * Where Controls lives: Joey64's own `files/controls/` (both the launcher and the game screen read
 * it; the game screen runs while the launcher is paused, so they never write at once).
 *  - `all.json`: All games, the four players.
 *  - `games/<save name>.json`: a game's own controls (mockups 8 and 9): a whole set, and in "own" each
 *    player's rows the game changed. Only those are the game's; every other row is All games' as it is now, so a
 * change on All games reaches every game (2026-11-17: it was a whole copy, and a game kept All games' old
 *    values as changes). A file from before has no "own": its own rows are the ones that differ from All games and
 * from the default (a row it was copied with that All games changed since was still the default, a Stick
 *    feel Range and Curve).
 *    Which controller each player has is always All games'.
 *  - `hotkeys.json`: the built-in controls' hotkey button and hotkeys, and the speeds and modes every controller shares.
 *  - `pads.json` (2026-12-25): what belongs to each controller, by [PadIds]' id ([BUILT_IN] for this device's own): its name,
 *    its buttons and sticks, its hotkeys. A player's controller has in `all.json` what it plays with, and the same is kept
 *    here, so it has it again after another took its player. The pak stays the player's. An install from before has none:
 *    each player's buttons go to the controller they have and every controller seen gets the shared hotkeys ([startPads]);
 *    the files as they were are copied to `before-pads/`.
 * Written whole (`.part`, then renamed). A file that can't be read is logged and the defaults used.
 */
class ControlsStore(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "controls"))

    private val all = File(dir, "all.json")
    private val games = File(dir, "games")
    private val hotkeysFile = File(dir, "hotkeys.json")

    /** all.json as it is, for what [book] itself is made from. */
    private fun fileAll(): ControlsSet = read(all)?.let { ControlsSet.fromJson(it) } ?: ControlsSet.defaults()
    private fun rawAll(): ControlsSet = fileAll().let { if (all.isFile && padsFile.isFile) taken(it, book()) else it }
    /** Its controllers by the names they're listed under ([padNames]). */
    fun all(): ControlsSet {
        val a = rawAll()
        if (a.players.none { it.device is DeviceChoice.Pad }) return a
        val names = padNames()
        return ControlsSet(a.players.map { p -> (p.device as? DeviceChoice.Pad)?.let { d ->
            names[d.descriptor]?.takeIf { it.isNotBlank() && it != d.name }?.let { p.copy(device = d.copy(name = it)) } } ?: p })
    }
    fun saveAll(set: ControlsSet) {
        // A settings edit can precede the first connection event after upgrading.
        // Capture legacy assignments before None or a replacement overwrites them.
        if (!seenFile.isFile && all.isFile) seenSet()
        // What the players' controllers have now, before another takes their place (all.json is also written by a restore).
        val old = if (all.isFile) all() else null
        openBook()
        write(all, set.toJson())
        for (p in set.players) (p.device as? DeviceChoice.Pad)?.let { markPadSeen(it.descriptor, it.name) }
        keepSetups(listOfNotNull(old, set))
    }

    // ---- What belongs to each controller (pads.json) ----
    /**
     * [apart]: it was there at the same time as the one of its name and the other kind, so they are two ([samePad]). [was]: the
     * id it had until now, while all.json or seen.txt may still have it.
     */
    private data class PadEntry(val name: String, val setup: PlayerSetup?, val hotkeys: Hotkeys?, val apart: Boolean = false, val was: String? = null)
    private val padsFile = File(dir, "pads.json")
    @Volatile private var padsCache: Triple<Long, Long, Map<String, PadEntry>>? = null

    /** The controllers Joey64 knows, in the order it met them. */
    @Synchronized private fun book(): Map<String, PadEntry> {
        if (padsFile.isFile) {
            val t = padsFile.lastModified(); val n = padsFile.length()
            padsCache?.takeIf { it.first == t && it.second == n }?.let { return it.third }
            read(padsFile)?.let { o -> return readPads(o).also { padsCache = Triple(t, n, it) } }
        }
        return startPads()
    }

    private fun readPads(o: JSONObject): Map<String, PadEntry> {
        val out = LinkedHashMap<String, PadEntry>()
        val a = o.optJSONArray("pads") ?: return out
        val d = ControlsSet.defaults().players[0]
        val ids = PadIds.Moving()
        for (i in 0 until a.length()) {
            val p = a.optJSONObject(i) ?: continue
            val was = p.optString("id").takeIf { it.isNotEmpty() } ?: continue
            val id = ids.current(was, p.optString("name"))
            // One kept by its name already has what it was changed to since.
            if (id != was && id in out) continue
            out[id] = PadEntry(p.optString("name"), p.optJSONObject("setup")?.let { PlayerSetup.fromJson(it, d) }, p.optJSONObject("hotkeys")?.let { Hotkeys.fromJson(it) }, p.optBoolean("apart"), p.optString("was").ifEmpty { null })
        }
        return out
    }

    private fun writePads(b: Map<String, PadEntry>): Boolean {
        val a = org.json.JSONArray()
        for ((id, e) in b) a.put(JSONObject().put("id", id).put("name", e.name).apply {
            e.setup?.let { put("setup", it.toJson()) }; e.hotkeys?.let { put("hotkeys", it.toJson()) }; if (e.apart) put("apart", true); e.was?.let { put("was", it) } })
        if (!written(padsFile, JSONObject().put("version", 1).put("pads", a))) return false
        padsCache = Triple(padsFile.lastModified(), padsFile.length(), b)
        return true
    }

    /** The first start with `pads.json` (see the class's note). Nothing is saved while there are no controls yet. */
    private fun startPads(): Map<String, PadEntry> {
        val had = listOf(all, hotkeysFile, seenFile).filter { it.isFile }
        if (had.isEmpty()) return emptyMap()
        val keep = File(dir, OLD_DIR)
        // Without pads.json the copy may have been cut off: what is missing, or there in part, is copied then.
        val kept = padsFile.exists() || had.map { f ->
            try { keepOld(f, File(keep, f.name)); true } catch (e: Exception) { JLog.e(TAG, "can't copy ${f.name} from before: $e"); false }
        }.all { it }
        val b = LinkedHashMap<String, PadEntry>()
        val hk = hotkeys()
        if (all.isFile) for (p in fileAll().players) {
            val id = idOf(p.device) ?: continue
            if (id !in b) b[id] = PadEntry(nameIn(b, p.device), p, hk.takeIf { id != BUILT_IN })
        }
        // Known by ID only: named, and listed, once they connect again.
        for (id in seenFileSet()) if (id !in b && !PadIds.shared(id)) b[id] = PadEntry("", null, hk)
        // One that couldn't be copied is tried again at every look, until something is changed ([openBook]).
        if (!kept) return b
        writePads(b)
        JLog.i(TAG, "controls: buttons and hotkeys are each controller's own now, ${b.size} known")
        return b
    }

    private fun keepOld(f: File, to: File) {
        val now = f.readBytes()
        if (to.isFile) { val had = to.readBytes(); if (had.size >= now.size || !now.copyOf(had.size).contentEquals(had)) return }
        to.parentFile?.mkdirs()
        val part = File(to.parentFile, to.name + ".part")
        part.writeBytes(now)
        if (!part.renameTo(to)) { to.delete(); if (!part.renameTo(to)) throw java.io.IOException("can't rename ${part.name}") }
    }

    /** Before the first file is written: a fresh install has no controls from before to take over or copy. */
    @Synchronized private fun openBook() {
        if (listOf(padsFile, all, hotkeysFile, seenFile).none { it.isFile }) writePads(emptyMap())
        else book().let { if (!padsFile.isFile) writePads(it) }
    }

    private fun nameIn(b: Map<String, PadEntry>, d: DeviceChoice) = (d as? DeviceChoice.Pad)?.let { PadIds.name(it.descriptor, it.name, b.mapValues { e -> e.value.name }) } ?: ""

    /** The controllers in [sets] have these buttons and sticks, the last set's where two differ. */
    @Synchronized private fun keepSetups(sets: List<ControlsSet>) {
        val was = book()
        val b = LinkedHashMap(was)
        for (set in sets) for (p in set.players) {
            val id = idOf(p.device) ?: continue
            val e = b[id]
            if (e?.setup != p) b[id] = PadEntry(e?.name?.takeIf { it.isNotBlank() } ?: nameIn(b, p.device), p, e?.hotkeys ?: hotkeys().takeIf { id != BUILT_IN }, e?.apart == true, e?.was)
        }
        if (b != was || !padsFile.isFile) writePads(b)
    }

    /**
     * Controller [id], connected as [raw], has a second id where a handheld passes controllers on: its copy goes by its name,
     * the controller itself, when the handheld leaves it alone, by its descriptor. Saved under the other one, it takes over
     * what that has, its player too, and there is one entry. Saved under both, what it plays with now stays, else what it met
     * last; the player is the lower one. Only for the one saved controller of that name, of the other kind and not
     * connected, that never played beside it ([keepApart]). [here]: every outside controller connected, by id and name.
     * [fit]: the buttons as this one sends them ([AutoMap.withKeysOf]).
     */
    @Synchronized fun samePad(id: String, raw: String, here: List<Pair<String, String>>, fit: (PlayerSetup) -> PlayerSetup = { it }): Boolean {
        val name = PadIds.plain(raw)
        if (name.isEmpty() || here.any { it.first != id && PadIds.plain(it.second) == name }) return false
        changeOver()
        val b = book()
        val was = b.keys.filter { it != id && it != BUILT_IN && PadIds.plain(b.getValue(it).name) == name }.singleOrNull() ?: return false
        // Connected too, by whatever name it has now.
        if (here.any { it.first == was } || !PadIds.twoKinds(id, was) || b.getValue(was).apart || b[id]?.apart == true) return false
        // The files still have a third id of it: once they could be written.
        if (b.getValue(was).was.let { it != null && it != id } || b[id]?.was.let { it != null && it != was }) return false
        val players = if (hasAll()) rawAll().players else emptyList()
        fun player(k: String) = players.indexOfFirst { idOf(it.device) == k }
        fun setup(k: String) = players.getOrNull(player(k)) ?: b[k]?.setup
        val met = b.keys.toList()
        val ids = listOf(was, id).sortedWith(compareByDescending<String> { player(it) >= 0 }.thenByDescending { setup(it) != null }.thenByDescending { met.indexOf(it) })
        val pad = DeviceChoice.Pad(id, name)
        val own = ids.firstNotNullOfOrNull { setup(it) }?.copy(device = pad)?.let(fit)
        val to = ids.map { player(it) }.filter { it >= 0 }.minOrNull()
        val out = LinkedHashMap<String, PadEntry>()
        for ((k, e) in b) if (k !in ids) out[k] = e else if (id !in out)
            out[id] = PadEntry(name, to?.let { own?.staysWith(players[it]) } ?: own, ids.firstNotNullOfOrNull { b[it]?.hotkeys }, was = was)
        seenSet()  // started, if there was none
        if (!writePads(out)) return false
        changeOver()
        fun kind(k: String) = if (k.startsWith(PadIds.BY_NAME)) "passed on" else "itself"
        JLog.i(TAG, "controls: $name, ${kind(id)}, is the one saved ${kind(was)}" + (if (id in b) ", saved twice, with the settings of the one ${kind(ids[0])}" else "") +
            (to?.let { ", player ${it + 1}" } ?: ", no player"))
        return true
    }

    /** This controller's buttons for the player who had it as [p]: their pak and their second N64 controller stay as they were. */
    private fun PlayerSetup.staysWith(p: PlayerSetup) = withPlayersOwn(p).copy(second = p.second)

    /**
     * all.json's players [a] with each controller under the id it has now ([PadEntry.was]): the first player that had it under
     * either has its buttons, another has none. What is still under the old id is what [samePad] hasn't changed over yet.
     */
    private fun taken(a: ControlsSet, b: Map<String, PadEntry>): ControlsSet {
        var out = a
        for ((id, e) in b) {
            val was = e.was?.takeIf { it !in b } ?: continue
            if (out.players.none { idOf(it.device) == was }) continue
            val to = out.players.indexOfFirst { idOf(it.device).let { d -> d == was || d == id } }
            out = ControlsSet(out.players.mapIndexed { i, p -> val d = idOf(p.device)
                if (d != was && d != id) p else if (i != to) p.copy(device = DeviceChoice.None) else (e.setup ?: p).staysWith(p).copy(device = DeviceChoice.Pad(id, e.name)) })
        }
        return out
    }

    private fun takenSeen(seen: Set<String>, b: Map<String, PadEntry>): Set<String> {
        val now = b.filterValues { it.was != null && it.was !in b }
        return if (now.isEmpty()) seen else seen - now.values.map { it.was!! }.toSet() + now.keys
    }

    /** all.json and seen.txt have what [samePad] did; one that can't be read or written now is taken as if it had ([taken]), and written another time. */
    @Synchronized private fun changeOver() {
        if (!padsFile.isFile) return
        val b = book()
        if (b.values.none { it.was != null }) return
        if (all.isFile) { val a = ControlsSet.fromJson(raw(all) ?: return); val now = taken(a, b); if (now != a && !written(all, now.toJson())) return }
        val seen = try { if (seenFile.isFile) seenFile.readLines().filter { it.isNotBlank() }.toSet() else emptySet() } catch (e: Exception) { JLog.e(TAG, "can't read ${seenFile.name}: $e"); return }
        val now = takenSeen(seen, b)
        if (now != seen && !writtenText(seenFile, now.joinToString("") { it + "\n" })) return
        writePads(b.mapValues { it.value.copy(was = null) })
    }

    /** The controllers [here] (id and name) were there at the same time, not just while a handheld took one over: two of one name are two, whichever connects next ([samePad]). */
    @Synchronized fun keepApart(here: List<Pair<String, String>>) {
        if (here.size < 2) return
        val b = book()
        val two = here.filter { (a, name) -> b[a]?.apart == false && here.any { (o, other) -> PadIds.twoKinds(a, o) && PadIds.plain(other) == PadIds.plain(name) } }.map { it.first }
        if (two.isNotEmpty()) writePads(b.mapValues { (id, e) -> if (id in two) e.copy(apart = true) else e })
    }

    /** The names controllers are listed under, by [PadIds]' id. */
    fun padNames(): Map<String, String> = book().filterKeys { it != BUILT_IN }.mapValues { it.value.name }
    fun padName(id: String, raw: String): String = PadIds.name(id, raw, padNames())
    /** Every controller but this device's own that Joey64 has a name for, in the order it met them. */
    fun knownPads(): List<DeviceChoice.Pad> = padNames().filterValues { it.isNotBlank() }.map { DeviceChoice.Pad(it.key, it.value) }

    /** The buttons and sticks [choice] had last, or null for a controller that never had a player. */
    fun ownSetup(choice: DeviceChoice): PlayerSetup? {
        val id = idOf(choice) ?: return null
        if (hasAll()) rawAll().players.firstOrNull { it.device == choice }?.let { return it }
        return book()[id]?.setup
    }

    /** What [player] plays [saveName] with on [choice], without giving it to them: its own buttons or [auto], the game's rows over them. */
    fun playing(saveName: String?, player: Int, choice: DeviceChoice, auto: PlayerSetup): PlayerSetup {
        val a = all()
        val set = a.with(player, (ownSetup(choice) ?: auto).withPlayersOwn(a.players[player]).copy(device = choice))
        val g = saveName?.let { read(gameFile(it)) } ?: return set.players[player]
        return resolve(ControlsSet.fromJson(g), g.optJSONArray("own"), set).players[player].copy(device = choice)
    }

    /**
     * Controllers (by [android.view.InputDevice.descriptor]) Joey64 has given a player or seen in a game, `seen.txt`, one a
     * line. Only a controller not in it is given to a free player at its first press (2026-11-17: a player set to None
     * got the pad back at its next press), so None stays None for one seen before.
     */
    private val seenFile = File(dir, "seen.txt")
    // The launcher and the game screen each have a store, so the file is the truth: kept in memory while its time and size
    // stay the same (release audit 2026-11-22: it was read whole on the input thread at a controller's first press).
    @Volatile private var seenCache: Triple<Long, Long, Set<String>>? = null
    private fun seenSet(): Set<String> { goByName(); return seenFileSet().let { if (padsFile.isFile) takenSeen(it, book()) else it } }
    private fun seenFileSet(): Set<String> = try {
        if (!seenFile.isFile) seedSeen()
        if (!seenFile.isFile) emptySet() else {
            val t = seenFile.lastModified(); val n = seenFile.length()
            seenCache?.takeIf { it.first == t && it.second == n }?.third
                ?: seenFile.readLines().filter { it.isNotBlank() }.toSet().also { seenCache = Triple(t, n, it) }
        }
    } catch (e: Exception) { JLog.e(TAG, "can't read ${seenFile.name}: $e"); emptySet() }

    /**
     * An install updated from a version without `seen.txt` (0.2.5 and before): the controllers Global already gives a
     * player count as seen, so the new controller card doesn't ask about a pad that already plays (release audit
     * 2026-11-22: it asked, focused a free player, and A moved the pad off Player 1).
     */
    private fun seedSeen() {
        if (!all.isFile) return
        val pads = fileAll().players.mapNotNull { (it.device as? DeviceChoice.Pad)?.descriptor?.takeIf { d -> d.isNotEmpty() } }
        dir.mkdirs(); seenFile.writeText(pads.joinToString("") { it + "\n" })
        JLog.i(TAG, "seen.txt started from Global: ${pads.size} controllers")
    }
    // One that goes by its name since the update is in seen.txt by its old id.
    fun padSeen(descriptor: String): Boolean = descriptor in seenSet() || descriptor.startsWith(PadIds.BY_NAME) && descriptor in book()
    /**
     * Whether [descriptor] may be one seen before: a controller a handheld passes on, and seen.txt has the id all of those shared
     * until 0.2.19. Which of them that was isn't known, and its player may have been set to None, so it takes no player unasked.
     */
    fun padMaybeSeen(descriptor: String): Boolean = padSeen(descriptor) || descriptor.startsWith(PadIds.BY_NAME) && seenSet().any { PadIds.shared(it) }
    /** [name]: what it's listed under from now on. A controller met now starts with a copy of the built-in controls' hotkeys. */
    fun markPadSeen(descriptor: String, name: String = "") {
        if (descriptor.isEmpty()) return
        synchronized(this) {
            val b = book(); val e = b[descriptor]
            if (e == null || (e.name.isBlank() && name.isNotBlank()))
                writePads(b + (descriptor to PadEntry(if (name.isBlank()) "" else PadIds.name(descriptor, name, b.mapValues { it.value.name }), e?.setup, e?.hotkeys ?: hotkeys(), e?.apart == true, e?.was)))
        }
        if (descriptor in seenSet()) return
        try { dir.mkdirs(); seenFile.appendText(descriptor + "\n") } catch (e: Exception) { JLog.e(TAG, "can't write ${seenFile.name}: $e") }
    }
    /** Whether All games was ever saved (else the first run: [PadDevices.firstSet]). */
    fun hasAll(): Boolean = all.isFile

    internal fun prepareForEditing(first: ControlsSet) {
        if (!hasAll()) saveAll(first) else fillButtonsFrom(first)
    }

    /**
     * The players in all.json saved without buttons (a file holding only some settings, like the test devices' rumble-off
     * one) take [first]'s, this device's first-run set, instead of [ControlsSet.defaults]' position rule, which put N64 A
     * on the right button of a pad with Nintendo letters (RP5, 2026-12-01). Saved at once; true if any was filled.
     */
    fun fillButtonsFrom(first: ControlsSet): Boolean {
        val o = read(all) ?: return false
        val a = o.optJSONArray("players") ?: return false
        val missing = (0 until minOf(4, a.length())).filter { i -> a.optJSONObject(i)?.has("buttons") == false }
        if (missing.isEmpty()) return false
        val cur = all()
        saveAll(ControlsSet(List(4) { i ->
            if (i in missing) PlayerSetup.fromJson(a.getJSONObject(i), first.players[i]) else cur.players[i]
        }))
        JLog.i(TAG, "controls: players ${missing.map { it + 1 }} had no buttons saved, given this device's own")
        return true
    }

    /** [PadDevices.fixToggleFaceOnce] ran on this device's controls (`toggleface.done`). */
    private val toggleFaceFlag = File(dir, "toggleface.done")
    fun toggleFaceDone(): Boolean = toggleFaceFlag.isFile
    fun markToggleFaceDone() {
        try { dir.mkdirs(); toggleFaceFlag.writeText("1") } catch (e: Exception) { JLog.e(TAG, "can't write ${toggleFaceFlag.name}: $e") }
    }

    /** A game's own controls, or null when it uses All games. */
    /** A game's controls: All games' with the game's own rows (see the class's note); null when it has none. */
    fun game(saveName: String): ControlsSet? = read(gameFile(saveName))?.let { o -> resolve(ControlsSet.fromJson(o), o.optJSONArray("own"), all()) }

    /** The rows [saveName] has of its own, for each player: they stay the game's where All games has the same value now. */
    fun ownRows(saveName: String): List<Set<String>> = read(gameFile(saveName))?.let { o ->
        val g = ControlsSet.fromJson(o); val base = all()
        List(4) { i -> ownOf(g.players[i], o.optJSONArray("own"), i, base.players[i]) }
    } ?: List(4) { emptySet() }

    /**
     * Saves [set] as [saveName]'s: its own rows are the ones that differ from All games and the ones it had that [set]
     * leaves as they were, the same as All games' now or not, without [drop] (rows put back on All games', by player);
     * none, and the file goes. [from]: the game [set] comes from, whose own rows count (a copy to another game).
     */
    fun saveGame(saveName: String, set: ControlsSet, drop: Map<Int, Set<String>> = emptyMap(), from: String = saveName) {
        val a = all()
        val had = ownRows(from); val old = game(from)
        val own = List(4) { i ->
            val mine = set.players[i].copy(device = a.players[i].device)
            val kept = if (old == null) emptySet() else had[i] - mine.differences(old.players[i].copy(device = mine.device)) - drop[i].orEmpty()
            val changed = mine.differences(a.players[i]) + kept
            // A selected layout owns all its directions, even those currently identical to Global.
            if ("Stick" in changed && (mine.lastCustom != null || mine.editingCustom))
                changed + (layoutRows - drop[i].orEmpty()) else changed
        }
        if (own.all { it.isEmpty() }) { removeGame(saveName); return }
        write(gameFile(saveName), set.toJson().put("own", org.json.JSONArray().apply { own.forEach { put(org.json.JSONArray(it.sorted())) } }))
    }
    fun removeGame(saveName: String) { if (!gameFile(saveName).delete() && gameFile(saveName).exists()) JLog.e(TAG, "can't remove $saveName's controls") }

    /** The games with their own controls, by save name. */
    fun gamesWithOwn(): List<String> = games.listFiles { f -> f.isFile && f.name.endsWith(".json") }
        ?.map { it.name.removeSuffix(".json") }?.sorted() ?: emptyList()

    /**
     * What a game plays with: its own buttons, sticks and paks when it has them, with All games'
     * controller for each player.
     */
    fun forGame(saveName: String?): ControlsSet {
        val a = all()
        val g = saveName?.let { game(it) } ?: return a
        return ControlsSet(List(4) { i -> g.players[i].copy(device = a.players[i].device) })
    }


    /** Profiles (Controls extras), `profiles/<name>.json`, newest first. */
    fun profiles(): List<Profile> {
        val fallback = ControlsSet.defaults().players[0]
        return profilesDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.mapNotNull { f -> read(f)?.let { Profile.fromJson(it, fallback) }?.takeIf { it.name.isNotBlank() } }
            ?.sortedByDescending { it.savedAt } ?: emptyList()
    }

    /** Saves [p], replacing a profile of the same name. */
    fun saveProfile(p: Profile) {
        profiles().firstOrNull { it.name.equals(p.name, ignoreCase = true) && it.name != p.name }?.let { removeProfile(it.name) }
        write(profileFile(p.name), p.toJson())
    }

    fun removeProfile(name: String) {
        val f = profileFile(name)
        if (!f.delete() && f.exists()) JLog.e(TAG, "can't remove a controls profile")
    }

    /** Renames a profile; the saved time stays. False when it doesn't exist or [new] is taken by another. */
    fun renameProfile(old: String, new: String): Boolean {
        val all = profiles()
        val p = all.firstOrNull { it.name == old } ?: return false
        if (new.isBlank() || all.any { it.name != old && it.name.equals(new, ignoreCase = true) }) return false
        // The new file first and the old one after: a failed write keeps the profile (code audit 3, p4 L8). Names that
        // differ only in case share one file.
        if (!written(profileFile(new), p.copy(name = new).toJson())) return false
        if (profileFile(new) != profileFile(old)) removeProfile(old)
        return true
    }

    /** Controls › Connecting (newpad3 mockup 2026-11-17): `connecting.json`, the same for every game. */
    private val connectingFile = File(dir, "connecting.json")
    fun connecting(): ConnectSettings = read(connectingFile)?.let { ConnectSettings.fromJson(it) } ?: ConnectSettings()
    fun saveConnecting(c: ConnectSettings) = write(connectingFile, c.toJson())

    fun hotkeys(): Hotkeys = read(hotkeysFile)?.let { Hotkeys.fromJson(it) } ?: Hotkeys()
    fun saveHotkeys(h: Hotkeys) { openBook(); write(hotkeysFile, h.toJson()) }

    /** Controller [id]'s hotkeys: its own buttons, the speeds and modes they all share. */
    fun hotkeysFor(id: String): Hotkeys {
        val h = hotkeys()
        return if (id == BUILT_IN) h else book()[id]?.hotkeys?.let { h.withButtonsOf(it) } ?: h
    }

    /** Saves [h] as controller [id]'s; its speeds and modes are every controller's. [name]: for one not met before. */
    fun saveHotkeysFor(id: String, h: Hotkeys, name: String = "") {
        if (id == BUILT_IN) { saveHotkeys(h); return }
        val shared = hotkeys()
        // Met first: it takes the built-in controls' hotkeys as they are, then its own.
        markPadSeen(id, name)
        synchronized(this) {
            val b = book(); val e = b[id] ?: return
            if (e.hotkeys?.let { shared.withButtonsOf(it) } != shared.withButtonsOf(h)) writePads(b + (id to e.copy(hotkeys = h)))
        }
        val all = h.withButtonsOf(shared)
        if (all != shared) saveHotkeys(all)
    }

    /** A settings copy from before `pads.json` came in: its hotkeys were every controller's. */
    @Synchronized fun hotkeysToAll() {
        if (!padsFile.isFile) return
        val h = hotkeys()
        writePads(book().mapValues { (id, e) -> if (id == BUILT_IN) e else e.copy(hotkeys = h) })
    }

    private fun gameFile(saveName: String) = File(games, safe(saveName) + ".json")
    private val profilesDir = File(dir, "profiles")
    private fun profileFile(name: String) = File(profilesDir, safe(name.lowercase()) + ".json")

    private fun read(f: File): JSONObject? { goByName(); return raw(f) }

    private val byNameFlag = File(dir, BY_NAME_DONE)
    /** [restores] when this last looked. */
    private var lookedByName = -1

    /** Once an install, and again after a restore: controllers a handheld passes on go by their names in every file, before the first is read ([PadIds]). */
    @Synchronized fun goByName() {
        if (lookedByName == restores) return
        lookedByName = restores
        goByNameOnce()
        changeOver()
    }

    private fun goByNameOnce() {
        if (!dir.isDirectory || byNameFlag.exists()) return
        val files = (listOf(all, padsFile) + games.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty().sorted()).mapNotNull { f -> raw(f)?.let { f to it } }
        if (files.isEmpty()) return
        val changed = ControlsCarry.byName(files.map { it.second })
        val ok = changed.map { written(files[it].first, files[it].second) }.all { it }
        if (changed.isNotEmpty()) JLog.i(TAG, "controls: passed-on controllers go by their names now, in ${changed.size} files")
        if (ok) try { byNameFlag.writeText("") } catch (e: Exception) { JLog.e(TAG, "can't note that controllers go by name: $e") }
    }

    private fun raw(f: File): JSONObject? {
        if (!f.isFile) return null
        return try { JSONObject(f.readText()) } catch (e: Exception) { JLog.e(TAG, "can't read ${said(f)}: ${e.javaClass.simpleName}"); null }
    }

    /** [f] in the log: a profile's file is named by the player, and what it can't parse is quoted in the exception. */
    private fun said(f: File) = if (f.parentFile == profilesDir) "a controls profile" else f.name

    private fun write(f: File, o: JSONObject) { written(f, o) }

    /** Writes [o] to [f] whole (a part file renamed in); false, logged, when it couldn't. */
    private fun written(f: File, o: JSONObject): Boolean = writtenText(f, o.toString(1))

    private fun writtenText(f: File, text: String): Boolean = try {
        f.parentFile?.mkdirs()
        val part = File(f.parentFile, f.name + ".part")
        part.writeText(text)
        if (!part.renameTo(f)) { f.delete(); if (!part.renameTo(f)) throw java.io.IOException("can't rename the part file") }
        true
    } catch (e: Exception) {
        JLog.e(TAG, "can't write ${said(f)}: ${if (f.parentFile == profilesDir) e.javaClass.simpleName else "$e"}"); false
    }

    companion object {
        /** This device's own controls in `pads.json`. */
        const val BUILT_IN = "builtin"
        /** The controls as they were before `pads.json`. */
        const val OLD_DIR = "before-pads"
        internal const val BY_NAME_DONE = "byname.done"
        @Volatile private var restores = 0
        /** The files in [dir] were replaced by a copy's: every store looks at the ids in them anew. */
        fun restored(dir: File) { ControlsStore(dir).changeOver(); File(dir, BY_NAME_DONE).delete(); restores++ }
        fun idOf(d: DeviceChoice): String? = when (d) {
            DeviceChoice.BuiltIn -> BUILT_IN
            DeviceChoice.None, DeviceChoice.Second -> null
            is DeviceChoice.Pad -> d.descriptor.takeIf { it.isNotEmpty() }
        }

        /** [g]'s players over [all]'s: each takes only its own rows ([own]'s; for a file without it, see the class's note). */
        fun resolve(g: ControlsSet, own: org.json.JSONArray?, all: ControlsSet): ControlsSet = ControlsSet(List(4) { i ->
            val mine = g.players[i]; val base = all.players[i]
            base.withRowsFrom(mine, ownOf(mine, own, i, base)).copy(device = mine.device)
        })
        private fun ownOf(mine: PlayerSetup, own: org.json.JSONArray?, i: Int, base: PlayerSetup): Set<String> =
            own?.optJSONArray(i)?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }
                ?: (mine.copy(device = base.device).differences(base) intersect mine.differences(ControlsSet.defaults().players[i].copy(device = mine.device)))
        private const val TAG = "Joey64Controls"
        private val RESERVED = Regex("""[\\/:*?"<>|\u0000-\u001f]""")
        /** A save name as a file name: path separators and other unsafe characters become '_'. */
        fun safe(name: String) = name.replace(RESERVED, "_").take(150)
    }
}

/**
 * Auto pak (plan, Phase 4): the Rumble Pak for the games the core's list says use one (and don't
 * save only to a Controller Pak), the Controller Pak for the rest. Built by devtools/make-pakdb.py.
 */
object PakDb {
    @Volatile private var rumble: Set<String>? = null

    /**
     * Accessories Auto plugs in by game, with no menu (2026-12-01). The Bio Sensor: Tetris 64, the
     * one game the core's ROM database marks Biopak=Yes, and its dumps that point at it (RefMD5); the sensor clips on
     * controller 1, so player 1 with the pak on Auto. The core fakes a steady pulse (biopak.c).
     */
    val BIO_SENSOR_GAMES = setOf(
        "7c8efcf4fba28f9f5b5ea10a71283bf3", // Tetris 64 (J) [!]
        "1587b17344a43532b791dceb237d2bfc", // [T+Ita]
        "ecc06617156122882c4fa4bbcd241a4f", // [b1]
        "9036bb44a51a62cb0a74c288ebb850c7", // [b2]
    )

    /**
     * The N64 Mouse in port 1 (core N64_MOUSE=1: player 1's stick moves it, A and B click): Mario Artist Paint Studio
     * (64DD disk, its English patch, the cart hacks, the 1999 protos), from the core's ROM database. Not Mario no
     * Photopie: it isn't a mouse game (N64Brew lists only the Mario Artist disks) and with a mouse in port 1 it stays on
     * its title (queue N64 Mouse line, 2026-12-01).
     */
    val MOUSE_GAMES = setOf(
        "8485643e5830cd67ed4c0a5fd49e2491", // Mario Artist Paint Studio (J), disk
        "b17771664daf95d7e61d8549a8ceacc6", // Paint Studio [English v2.1]
        "9c1e3d607b1cc5fb90ad62d3f02a50ed", // Paint Studio (J) [CART HACK]
        "e811554e6c6a61be750a1ed315909840", // Paint Studio [CART HACK] [T+Eng0.2_LuigiBlood]
        "4d02f5a719bd455f67721c64b16ae0cb", // Paint Studio (1999-02-11 Proto)
        "a76b619ec832a7e2abcfbdfeb5375e39", // Paint Studio (1999-02-11 Proto)
    )

    /** Player [player] with the pak [picked] gets the Bio Sensor in [md5]'s game. */
    fun bioSensor(player: Int, picked: Pak, md5: String?) = player == 0 && picked == Pak.Auto && md5 != null && md5.lowercase() in BIO_SENSOR_GAMES

    /** [md5]'s game takes the N64 Mouse in port 1. */
    fun mouse(md5: String?) = md5 != null && md5.lowercase() in MOUSE_GAMES

    fun load(context: Context): Set<String> = rumble ?: try {
        context.assets.open("pakdb.tsv").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }.filter { it.length == 32 && !it.startsWith("#") }.toHashSet()
        }
    } catch (e: Exception) {
        JLog.e("Joey64Controls", "can't read pakdb.tsv: $e"); emptySet()
    }.also { rumble = it }

    @Volatile private var transferAuto: Set<String>? = null

    /** Games whose only pak is the Transfer Pak (assets/tpakauto.tsv: Pokemon Stadium; 2026-11-17). */
    fun loadTransferAuto(context: Context): Set<String> = transferAuto ?: try {
        context.assets.open("tpakauto.tsv").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }.filter { it.length == 32 && !it.startsWith("#") }.toHashSet()
        }
    } catch (e: Exception) {
        JLog.e("Joey64Controls", "can't read tpakauto.tsv: $e"); emptySet()
    }.also { transferAuto = it }

    // Hacks also use the retail ID. Match the cartridge name too and preserve every
    // database entry, including games with no automatic accessory in pakdb.tsv.
    internal fun remixHeader(id: String?, name: String?) =
        (name == "SMASH REMIX" && (id == "NALE" || id == "NALP")) ||
            (name == "REMIX EXTRA" && id == "NALE")

    fun unlistedRemix(context: Context, md5: String?, id: String?, name: String?) =
        remixHeader(id, name) && md5 != null &&
            md5.lowercase() !in com.joeysretro.joey64.emulation.SaveTypes.load(context).md5

    fun auto(rumbleGames: Set<String>, transferGames: Set<String>, md5: String?, remix: Boolean = false): Pak = when {
        md5 == null -> Pak.Controller
        md5.lowercase() in transferGames -> Pak.Transfer
        md5.lowercase() in rumbleGames || remix -> Pak.Rumble
        else -> Pak.Controller
    }

    @Volatile private var cpOnly: Set<String>? = null

    /**
     * Games with no Rumble Pak support that use the Controller Pak (assets/pakonly.tsv, devtools/make-pakdb.py;
     * 2026-11-16: a game without Rumble Pak support gets the Controller Pak as its only pak).
     * They read any pak as a Controller Pak: Cruis'n USA with a Rumble Pak stops at "ERROR ACCESSING PAK!".
     */
    fun loadControllerOnly(context: Context): Set<String> = cpOnly ?: try {
        context.assets.open("pakonly.tsv").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }.filter { it.length == 32 && !it.startsWith("#") }.toHashSet()
        }
    } catch (e: Exception) {
        JLog.e("Joey64Controls", "can't read pakonly.tsv: $e"); emptySet()
    }.also { cpOnly = it }

    fun controllerOnly(controllerOnlyGames: Set<String>, md5: String?) = md5 != null && md5.lowercase() in controllerOnlyGames

    /** The pak [picked] gives the game with [md5]: Auto's pick, and the Controller Pak where a Controller-Pak-only game has the Rumble Pak. */
    fun resolve(picked: Pak, rumbleGames: Set<String>, transferGames: Set<String>, controllerOnlyGames: Set<String>, md5: String?, remix: Boolean = false): Pak = when {
        picked == Pak.Auto -> auto(rumbleGames, transferGames, md5, remix && !controllerOnly(controllerOnlyGames, md5))
        picked == Pak.Rumble && controllerOnly(controllerOnlyGames, md5) -> Pak.Controller
        else -> picked
    }
}
