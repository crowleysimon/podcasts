package com.crowleysimon.podcasts.playback.library

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.playback.PlaybackControllerPolicy
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
open class LibrarySessionCallback(
    private val library: LibrarySource,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val context: Context,
    private val controllerPolicy: PlaybackControllerPolicy = PlaybackControllerPolicy(context.packageName),
) : MediaLibrarySession.Callback {

    constructor(
        library: LibrarySource,
        scope: CoroutineScope,
        context: Context,
    ) : this(library, scope, Dispatchers.Main.immediate, context)

    constructor(
        context: Context,
        library: LibrarySource,
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    ) : this(library, scope, dispatcher, context)

    private val searchResults = SearchResultCache(library)

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (!canBrowse(browser)) return denied()
        return future {
            LibraryResult.ofItem(rootItem(), params)
        }
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (!canBrowse(browser)) return denied()
        return future {
            LibraryResult.ofItemList(
                library.children(parentId, page, pageSize).mapNotNull(::toMediaItem),
                params,
            )
        }
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        if (!canBrowse(browser)) return denied()
        return future {
            itemResult(library.item(mediaId))
        }
    }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> {
        if (!canBrowse(browser)) return denied()
        return future {
            val results = searchResults.search(query)
            if (query.isNotEmpty()) {
                session.notifySearchResultChanged(browser, query, results.size, params)
            }
            LibraryResult.ofVoid(params)
        }
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (!canBrowse(browser)) return denied()
        return future {
            LibraryResult.ofItemList(
                searchResults.page(query, page, pageSize).mapNotNull(::toMediaItem),
                params,
            )
        }
    }

    override fun onAddMediaItems(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> {
        if (!controllerPolicy.capabilities(controller).queueMutations) {
            return Futures.immediateFuture(emptyList())
        }
        return super.onAddMediaItems(session, controller, mediaItems)
    }

    internal fun canBrowse(controller: MediaSession.ControllerInfo): Boolean =
        controllerPolicy.capabilities(controller).library

    internal fun <T : Any> denied(): ListenableFuture<LibraryResult<T>> = Futures.immediateFuture(
        LibraryResult.ofError<T>(
            SessionError(SessionError.ERROR_PERMISSION_DENIED, "Controller cannot browse"),
        ),
    )

    internal fun itemResult(entry: LibraryEntry?): LibraryResult<MediaItem> =
        entry?.let(::toMediaItem)
            ?.let { LibraryResult.ofItem(it, null) }
            // Media3 annotates ofError with SessionError codes; this is the same value as
            // LibraryResult.RESULT_ERROR_BAD_VALUE.
            ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)

    internal fun toMediaItem(entry: LibraryEntry): MediaItem? {
        val metadata = MediaMetadata.Builder()
            .setTitle(entry.title)
            .setArtist(entry.subtitle)
            .setArtworkUri(entry.artworkUri?.let(Uri::parse))
            .setIsBrowsable(entry.isBrowsable)
            .setIsPlayable(entry.isPlayable)
            .apply { entry.durationMs?.let(::setDurationMs) }
            .build()
        val builder = MediaItem.Builder()
            .setMediaId(entry.id)
            .setMediaMetadata(metadata)
        if (entry.isPlayable) {
            val uri = entry.downloadPath?.let { Uri.fromFile(File(it)) }
                ?: entry.audioUrl?.let(Uri::parse)
                ?: return null
            builder.setUri(uri)
        }
        return builder.build()
    }

    private fun rootItem(): MediaItem = MediaItem.Builder()
        .setMediaId(PodcastLibrary.ROOT_ID)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(context.getString(R.string.app_name))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build(),
        )
        .build()

    internal fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        if (!scope.isActive) {
            future.setException(CancellationException("Scope is cancelled"))
            return future
        }
        scope.launch(dispatcher) {
            try {
                val value = block()
                if (!future.isCancelled) {
                    future.set(value)
                }
            } catch (cancellation: CancellationException) {
                future.cancel(true)
                throw cancellation
            } catch (throwable: Throwable) {
                if (!future.isCancelled) {
                    future.setException(throwable)
                }
            }
        }
        return future
    }
}
