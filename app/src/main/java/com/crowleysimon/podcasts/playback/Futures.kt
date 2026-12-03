package com.crowleysimon.podcasts.playback

import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

suspend fun <T> ListenableFuture<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addListener(
        {
            try {
                continuation.resume(get())
            } catch (throwable: Throwable) {
                continuation.resumeWithException(throwable)
            }
        },
        Executor { runnable -> runnable.run() },
    )
    continuation.invokeOnCancellation { cancel(false) }
}
