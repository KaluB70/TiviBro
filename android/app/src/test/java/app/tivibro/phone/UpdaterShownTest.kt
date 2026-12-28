package app.tivibro.phone

import app.tivibro.phone.update.UpdateStep
import app.tivibro.phone.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Test

/** The update card after an install (Updater.shown). */
class UpdaterShownTest {
    @Test fun doneFromTheUpdateBeforeDoesNotHideANewerOne() {
        assertEquals(UpdateStep.Idle, Updater.shown(UpdateStep.Done, "0.6.0-alpha.5035", "0.6.0-alpha.5034-debug"))
    }
    @Test fun doneStaysForTheReleaseThatIsInstalled() {
        assertEquals(UpdateStep.Done, Updater.shown(UpdateStep.Done, "0.6.0-alpha.5035", "0.6.0-alpha.5035-debug"))
    }
    @Test fun otherStepsAreShownAsTheyAre() {
        val d = UpdateStep.Downloading(1, 2)
        assertEquals(d, Updater.shown(d, "0.6.0-alpha.5035", "0.6.0-alpha.5034"))
        assertEquals(UpdateStep.Installing, Updater.shown(UpdateStep.Installing, "0.6.0-alpha.5035", "0.6.0-alpha.5034"))
    }
}
