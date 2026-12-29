package app.tivibro.phone.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which way the screen is kept around the full screen of the phone's own player (LocalTouch.kt). */
class LocalTurnTest {
    @Test fun howThePhoneIsHeld() {
        for (d in listOf(90, 75, 270, 285)) assertEquals(true, heldSideways(d))
        for (d in listOf(0, 15, 345, 359)) assertEquals(false, heldSideways(d))
        for (d in listOf(-1, 45, 180, 315)) assertNull(heldSideways(d))          // -1: lying flat
    }

    @Test fun theButtonKeepsItSidewaysUntilThePhoneIsTurned() {
        assertEquals(Hold.SIDE, holdAfter(full = true, wide = false, auto = true))
        assertFalse(turnFree(Hold.SIDE, false)); assertFalse(turnFree(Hold.SIDE, null)); assertTrue(turnFree(Hold.SIDE, true))
    }

    @Test fun leftWhileHeldSidewaysItStaysUprightUntilThePhoneIsToo() {
        assertEquals(Hold.UP, holdAfter(full = false, wide = true, auto = true))
        assertFalse(turnFree(Hold.UP, true)); assertFalse(turnFree(Hold.UP, null)); assertTrue(turnFree(Hold.UP, false))
    }

    @Test fun turnedByThePersonAndroidGoesOnTurningIt() {
        assertEquals(Hold.FREE, holdAfter(full = true, wide = true, auto = true))
        assertEquals(Hold.FREE, holdAfter(full = false, wide = false, auto = true))
    }

    @Test fun withoutAutoRotateOnlyTheButtonTurnsIt() {
        assertEquals(Hold.SIDE, holdAfter(full = true, wide = true, auto = false))
        assertEquals(Hold.FREE, holdAfter(full = false, wide = true, auto = false))
    }
}
