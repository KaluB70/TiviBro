package app.tivibro.phone

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** What is said about a TV, said about TiviBro on this phone while its own screens are on (HereWords.kt). */
class HereWordsTest {
    @After fun back() { I18n.here = false }

    @Test fun onlyOnThisPhonesScreens() {
        assertEquals("Watch on TV", tr("Watch on TV"))
        I18n.here = true
        assertEquals("Play", tr("Watch on TV"))
        assertEquals("TiviBro didn't answer.  Try again.", tr("The TV didn't answer.  Is it on, and on the same network?"))
        assertEquals("Reminder set for News", tr("Reminder set on the TV for {x}", "x" to "News"))
        assertEquals("Nothing about a screen", tr("Nothing about a screen"))
    }
}
