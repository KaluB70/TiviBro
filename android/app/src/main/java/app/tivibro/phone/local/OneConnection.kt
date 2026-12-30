/* A provider's login that allows one stream at a time, used on this phone and on TVs: the device started last plays, and
   the other lets go before it opens (app/js/oneconn.js does each device's part).  The phone app decides, as only it
   can reach every device. */
package app.tivibro.phone.local

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

/** A login ([key], "" for none) and how many streams it allows, 0 when the provider doesn't say. */
data class Login(val key: String, val max: Int)

/** What a device plays with, for how long ([age], ms), what it records with, and what it was asked about ([wants]). */
data class ConnUse(val on: Boolean = false, val key: String = "", val max: Int = 0, val age: Long = 0,
                   val rec: List<String> = emptyList(), val wants: List<Login> = emptyList()) {
    companion object {
        fun from(j: JSONObject) = ConnUse(j.optInt("on") == 1, j.optString("key"), j.optInt("max"), j.optLong("age"),
            j.optJSONArray("rec")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            j.optJSONArray("wants")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { Login(it.optString("key"), it.optInt("max")) } }.orEmpty())
    }
}

interface ConnLink {
    /** The other devices that may be playing. */
    fun others(id: String): List<String>
    /** Null when it doesn't answer, is closed, or is too old to know. */
    suspend fun look(id: String, k: String = ""): ConnUse?
    /** Ends what [id] plays with [key]; back once the provider has let the stream go. */
    suspend fun stop(id: String, key: String, by: String): Boolean
}

/** [go]: it may play.  The devices that were stopped, and those left alone because they record with the login. */
data class Claim(val go: Boolean = true, val stopped: List<String> = emptyList(), val recording: List<String> = emptyList())

class OneConnection(private val link: ConnLink) {
    companion object {
        private fun one(key: String, a: Int, b: Int) = key.isNotEmpty() && (a == 1 || b == 1)
        /** [theirs] started after [mine] with the same one-stream login. */
        fun lost(mine: ConnUse, theirs: ConnUse) = mine.on && theirs.on && mine.key == theirs.key && one(mine.key, mine.max, theirs.max) && theirs.age < mine.age
    }

    /** Before [target] plays channel [k] ("" for a movie), or something with the login [with] when that is known: the
     *  others using it let go, once [ask] says yes to stopping them. */
    suspend fun claim(target: String, k: String, with: Login? = null, ask: suspend (List<String>) -> Boolean): Claim = coroutineScope {
        val busy = link.others(target).map { d -> async { d to link.look(d) } }.awaitAll()
            .mapNotNull { (d, u) -> u?.takeIf { it.on || it.rec.isNotEmpty() }?.let { d to it } }
        if (busy.isEmpty()) return@coroutineScope Claim()
        val wants = if (with != null) listOf(with) else link.look(target, k)?.wants.orEmpty()
        val clash = busy.filter { (_, u) -> u.on && wants.any { it.key == u.key && one(u.key, it.max, u.max) } }
        val rec = busy.filter { (_, u) -> wants.any { it.key.isNotEmpty() && it.max == 1 && it.key in u.rec } }.map { it.first }
        if (clash.isNotEmpty() && !ask(clash.map { it.first })) return@coroutineScope Claim(go = false)
        val stopped = clash.map { (d, u) -> async { d.takeIf { link.stop(d, u.key, target) } } }.awaitAll().filterNotNull()
        Claim(true, stopped, rec)
    }
}
