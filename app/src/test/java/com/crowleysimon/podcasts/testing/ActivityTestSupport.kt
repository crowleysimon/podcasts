package com.crowleysimon.podcasts.testing

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

/**
 * Sends a key press through the REAL `Activity.dispatchKeyEvent` path.
 *
 * Returns whether the app CONSUMED the ACTION_DOWN, which is the family's
 * global-key contract: Call and the other global keys are consumed so the
 * platform never acts on them. Back is a special case: the app's own dispatch
 * branches do not handle it, but the framework's `onKeyDown` still reports it
 * consumed, so no key can be asserted unconsumed. Ignoring the result is
 * allowed, but a test that *claims* consumption must assert it.
 */
fun Activity.dispatchKey(keyCode: Int, repeatCount: Int = 0): Boolean {
    val downTime = SystemClock.uptimeMillis()
    val consumed = dispatchKeyEvent(
        KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, repeatCount),
    )
    dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_UP, keyCode, repeatCount))
    return consumed
}

/** The press must be consumed, so the platform does not act on it. */
fun assertConsumed(consumed: Boolean, what: String) {
    org.junit.Assert.assertTrue("$what must be consumed", consumed)
}

/**
 * The event stream a *held* key produces, in the order the framework delivers
 * it: `repeats + 1` ACTION_DOWNs whose repeatCount climbs from 0, then a single
 * ACTION_UP. `repeats = 3` is a four-event hold.
 *
 * [dispatchKey] takes a repeatCount too, but one event carrying
 * `repeatCount = 3` is a single delivery, not four. It is still the right tool
 * for "the guard sees a repeat", and a test uses that form directly, but the
 * regression this family shipped unguarded for is a *stream* of repeats, so
 * most key-repeat tests need the stream rather than a lone stamped event.
 *
 * This returns the events rather than dispatching them, because every event has
 * to be its own main-thread task with a frame boundary after it. On a handset
 * each repeat arrives on its own frame, so the composition has already
 * recomposed and the handler reads fresh state. Dispatch the whole list through
 * one `runOnUiThread` block and every repeat reads the same snapshot: a held
 * Down moves focus exactly once and the test passes for the wrong reason.
 *
 * See `family/guidelines.md` section 1 on key repeat, and `KeyRepeatTest` for
 * the pure predicates this exercises.
 */
fun holdKeyEvents(keyCode: Int, repeats: Int): List<KeyEvent> {
    val downTime = SystemClock.uptimeMillis()
    return buildList {
        for (repeat in 0..repeats) {
            add(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, keyCode, repeat))
        }
        add(KeyEvent(downTime, downTime, KeyEvent.ACTION_UP, keyCode, repeats))
    }
}

fun Activity.nextStartedIntent(): Intent? = shadowOf(this).nextStartedActivity

fun grantNotificationPermission() {
    val application = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
}

/**
 * Pumps the Robolectric main looper until [condition] holds, bounded to about
 * half a second.
 *
 * Cancelling a coroutine suspended on `Dispatchers.Main` only completes once
 * the main looper runs its cancellation continuation, and the Robolectric test
 * thread *is* the main looper. A `runBlocking { cancel(); join() }` teardown
 * therefore parks the very thread the continuation needs and deadlocks; drain
 * the looper first, then join. Mirrors `DownloadsMoreScreenTest`'s private
 * helper, which fixed this for the downloads screen.
 */
fun drainMainLooperUntil(condition: () -> Boolean) {
    val looper = shadowOf(Looper.getMainLooper())
    repeat(100) {
        if (condition()) return
        looper.idle()
        Thread.sleep(5)
    }
}
