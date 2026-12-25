package dev.carlospeter.phoneuse.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.carlospeter.phoneuse.LockRecovery
import dev.carlospeter.phoneuse.tr

@Composable
internal fun LockRecoveryScreen(resumes: Int) {
    val context = LocalContext.current
    val test by LockRecovery.state.collectAsStateWithLifecycle()
    Page("Lock recovery") {
        Panel("How it works") {
            Note("1.  The AI may lock your phone with lock_device.")
            Note("2.  If it needs the screen while the phone is locked, the action is held and you get an \"Unlock your phone\" notification.")
            Note("3.  You unlock the normal way. Phone Use never asks for, records or types your PIN, pattern or password.")
            Note("4.  Once Android confirms the unlock, the held action runs. You can cancel it from the notification instead.")
        }
        Panel("Test Lock Recovery") {
            when (test.step) {
                LockRecovery.Step.IDLE -> Note("Checks on this phone that locking is noticed and a waiting task resumes.")
                LockRecovery.Step.WAITING_FOR_LOCK -> Note("Now lock your phone with the power button.", Warn)
                LockRecovery.Step.WAITING_FOR_UNLOCK -> Note("Lock detected. Now unlock your phone.", Warn)
                LockRecovery.Step.PASSED -> Note(tr("Passed. %s", test.detail), Good)
                LockRecovery.Step.FAILED -> Note(tr("Failed. %s", test.detail), Warn)
            }
            if (test.step == LockRecovery.Step.WAITING_FOR_LOCK || test.step == LockRecovery.Step.WAITING_FOR_UNLOCK) {
                Secondary("Cancel test") { LockRecovery.cancel() }
            } else {
                Primary("Test Lock Recovery") { LockRecovery.start(context) }
            }
        }
        Panel("Limitations") { LockRecovery.limitations.forEach { Note("•  ${tr(it)}") } }
    }
}
