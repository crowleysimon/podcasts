package com.crowleysimon.podcasts.ui.format

import java.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Emits the current time, re-reading it every [intervalMs].
 *
 * Takes the DI-provided [Clock] rather than a `System::currentTimeMillis`
 * lambda: the s3-injected-clock rule allows a wall-clock read only in DI
 * wiring, and a lambda parameter made it easy to pass the raw system call
 * back in from a composable, which is exactly what happened.
 */
internal fun nowTicker(clock: Clock, intervalMs: Long): Flow<Long> = flow {
    while (true) {
        emit(clock.millis())
        delay(intervalMs)
    }
}
