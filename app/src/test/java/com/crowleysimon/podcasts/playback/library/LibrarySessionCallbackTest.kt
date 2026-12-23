package com.crowleysimon.podcasts.playback.library

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaSession
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.playback.PlaybackControllerPolicyTest.Companion.controller
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibrarySessionCallbackTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val callback = LibrarySessionCallback(
        library = EmptyLibrary,
        scope = CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
        context = context,
    )

    private object EmptyLibrary : LibrarySource {
        override suspend fun root() = emptyList<LibraryEntry>()
        override suspend fun children(parentId: String, page: Int, pageSize: Int) = emptyList<LibraryEntry>()
        override suspend fun item(id: String): LibraryEntry? = null
        override suspend fun search(query: String) = emptyList<LibraryEntry>()
    }

    @Test
    fun ownAndTrustedControllersMayBrowseButUntrustedControllersReceivePermissionDenied() {
        assertTrue(callback.canBrowse(controller(context.packageName, trusted = true)))
        assertTrue(callback.canBrowse(controller("com.android.systemui", trusted = true)))
        assertFalse(callback.canBrowse(controller("untrusted.controller", trusted = false)))

        val denied = callback.denied<Unit>().get()

        assertEquals(LibraryResult.RESULT_ERROR_PERMISSION_DENIED, denied.resultCode)
    }

    @Test
    fun playableEntryUsesTheLocalFileWhenDownloaded() {
        val item = callback.toMediaItem(
            LibraryEntry(
                id = "episode:e1",
                title = "Episode",
                subtitle = "Show",
                audioUrl = "https://example.com/e1.mp3",
                downloadPath = "/data/user/0/app/files/e1.mp3",
                isPlayable = true,
            ),
        )!!

        assertEquals("episode:e1", item.mediaId)
        assertEquals("file:///data/user/0/app/files/e1.mp3", item.localConfiguration?.uri.toString())
        assertEquals("Episode", item.mediaMetadata.title)
        assertEquals("Show", item.mediaMetadata.artist)
        assertTrue(item.mediaMetadata.isPlayable == true)
        assertFalse(item.mediaMetadata.isBrowsable == true)
    }

    @Test
    fun streamingEntryUsesTheRemoteUrl() {
        val item = callback.toMediaItem(
            LibraryEntry(
                id = "episode:e1",
                title = "Episode",
                audioUrl = "https://example.com/e1.mp3",
                isPlayable = true,
            ),
        )!!

        assertEquals("https://example.com/e1.mp3", item.localConfiguration?.uri.toString())
    }

    @Test
    fun browsableEntryHasNoPlayableUri() {
        val item = callback.toMediaItem(
            LibraryEntry(id = "podcast:p1", title = "Show", isBrowsable = true),
        )!!

        assertNull(item.localConfiguration)
        assertTrue(item.mediaMetadata.isBrowsable == true)
        assertFalse(item.mediaMetadata.isPlayable == true)
    }

    @Test
    fun playableEntryWithoutUriIsUnavailable() {
        val item = callback.toMediaItem(
            LibraryEntry(id = "episode:e1", title = "Episode", isPlayable = true),
        )

        assertNull(item)
    }

    @Test
    fun itemResultReturnsAnErrorForAnUnavailableEntry() {
        val result = callback.itemResult(
            LibraryEntry(id = "episode:e1", title = "Episode", isPlayable = true),
        )

        assertEquals(LibraryResult.RESULT_ERROR_BAD_VALUE, result.resultCode)
        assertNull(result.value)
    }

    @Test
    fun itemResultReturnsAnErrorForAMissingEntry() {
        val result = callback.itemResult(null)

        assertEquals(LibraryResult.RESULT_ERROR_BAD_VALUE, result.resultCode)
    }

    @Test
    fun itemResultReturnsThePlayableItem() {
        val result = callback.itemResult(
            LibraryEntry(
                id = "episode:e1",
                title = "Episode",
                audioUrl = "https://example.com/e1.mp3",
                isPlayable = true,
            ),
        )

        assertEquals(LibraryResult.RESULT_SUCCESS, result.resultCode)
        assertEquals("episode:e1", result.value?.mediaId)
    }

    @Test
    fun untrustedControllerCannotAddLibraryMediaItems() {
        val result = callback.onAddMediaItems(
            mock(MediaSession::class.java),
            controller("untrusted.player", trusted = false),
            listOf(MediaItem.Builder().setMediaId("episode:e1").build()),
        ).get()

        assertTrue(result.isEmpty())
    }

    @Test
    fun futureFailsWhenTheScopeIsAlreadyCancelled() {
        val scope = CoroutineScope(Job())
        scope.cancel()
        val callback = LibrarySessionCallback(EmptyLibrary, scope, context)

        val future = callback.future { 1 }

        assertTrue(future.isDone)
        try {
            future.get()
            fail("Expected the future to fail")
        } catch (expected: ExecutionException) {
            assertTrue(expected.cause is CancellationException)
        }
    }

    @Test
    fun futureCancelledByTheCallerStaysCancelled() = runTest {
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val callback = LibrarySessionCallback(EmptyLibrary, scope, context)
        val release = CompletableDeferred<Unit>()

        val future = callback.future {
            release.await()
            1
        }
        future.cancel(true)
        release.complete(Unit)
        advanceUntilIdle()

        assertTrue(future.isCancelled)
    }
}
