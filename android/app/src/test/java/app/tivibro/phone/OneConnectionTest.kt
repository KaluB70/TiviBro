package app.tivibro.phone

import app.tivibro.phone.local.ConnLink
import app.tivibro.phone.local.ConnUse
import app.tivibro.phone.local.Login
import app.tivibro.phone.local.OneConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OneConnectionTest {
    private class Fake(val uses: Map<String, ConnUse?>) : ConnLink {
        val stopped = mutableListOf<String>(); var looks = 0
        override fun others(id: String) = uses.keys.filter { it != id }
        override suspend fun look(id: String, k: String): ConnUse? { looks++; return uses[id] }
        override suspend fun stop(id: String, key: String, by: String): Boolean { stopped += "$id for $by"; return true }
    }
    private fun plays(key: String = "x|ann", max: Int = 1, age: Long = 0) = ConnUse(true, key, max, age)
    private fun wants(key: String = "x|ann", max: Int = 1) = ConnUse(wants = listOf(Login(key, max)))
    private val asked = mutableListOf<String>(); private var yes = true
    private fun claim(f: Fake) = runBlocking { OneConnection(f).claim("phone", "k") { asked += it; yes } }

    @Test fun theOtherDeviceIsStoppedFirst() { val f = Fake(mapOf("phone" to wants(), "tv" to plays())); assertEquals(listOf("tv"), claim(f).stopped); assertEquals(listOf("tv for phone"), f.stopped) }
    @Test fun askedFirstAndANoLeavesItPlaying() { yes = false; val f = Fake(mapOf("phone" to wants(), "tv" to plays())); assertFalse(claim(f).go); assertEquals(listOf("tv"), asked); assertTrue(f.stopped.isEmpty()) }
    @Test fun nothingToStopIsNotAsked() { yes = false; val f = Fake(mapOf("phone" to wants("x|bob"), "tv" to plays())); assertTrue(claim(f).go); assertTrue(asked.isEmpty()) }
    @Test fun aKnownLoginIsNotLookedUp() { val f = Fake(mapOf("phone" to null, "tv" to plays())); runBlocking { OneConnection(f).claim("phone", "", Login("x|ann", 0)) { true } }; assertEquals(listOf("tv for phone"), f.stopped) }
    @Test fun aLimitOnlyOneOfThemKnowsCounts() { val f = Fake(mapOf("phone" to wants(max = 0), "tv" to plays())); assertEquals(1, claim(f).stopped.size) }
    @Test fun twoConnectionsStopNothing() { val f = Fake(mapOf("phone" to wants(max = 2), "tv" to plays(max = 2))); claim(f); assertTrue(f.stopped.isEmpty()) }
    @Test fun anUnknownLimitStopsNothing() { val f = Fake(mapOf("phone" to wants(max = 0), "tv" to plays(max = 0))); claim(f); assertTrue(f.stopped.isEmpty()) }
    @Test fun anotherLoginStopsNothing() { val f = Fake(mapOf("phone" to wants("x|bob"), "tv" to plays())); claim(f); assertTrue(f.stopped.isEmpty()) }
    @Test fun withoutALoginNothingIsStopped() { val f = Fake(mapOf("phone" to wants(""), "tv" to plays(""))); claim(f); assertTrue(f.stopped.isEmpty()) }
    @Test fun nothingElseOnCostsNoSecondQuestion() { val f = Fake(mapOf("phone" to wants(), "tv" to ConnUse())); claim(f); assertEquals(1, f.looks) }
    @Test fun aTvThatDoesNotAnswerIsLeftOut() { val f = Fake(mapOf("phone" to wants(), "tv" to null)); assertTrue(claim(f).stopped.isEmpty()) }
    @Test fun aRecordingIsToldNotStopped() { val f = Fake(mapOf("phone" to wants(), "tv" to ConnUse(rec = listOf("x|ann")))); assertEquals(listOf("tv"), claim(f).recording); assertTrue(f.stopped.isEmpty()) }

    @Test fun theOneStartedLastKeepsIt() {
        assertTrue(OneConnection.lost(plays(age = 60_000), plays(age = 1_000)))
        assertFalse(OneConnection.lost(plays(age = 1_000), plays(age = 60_000)))
        assertFalse(OneConnection.lost(plays(age = 60_000), plays("x|bob", age = 1_000)))
        assertFalse(OneConnection.lost(plays(max = 2, age = 60_000), plays(max = 2, age = 1_000)))
        assertFalse(OneConnection.lost(ConnUse(), plays()))
    }
}
