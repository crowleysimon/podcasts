package com.crowleysimon.podcasts.ui.nav

import android.os.Bundle
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList

class Navigator {
    private val stack: SnapshotStateList<Screen> = mutableStateListOf(Screen.Home)

    val current: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun push(screen: Screen) {
        stack.add(screen)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun replaceTop(screen: Screen) {
        stack[stack.lastIndex] = screen
    }

    fun popToRoot() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun saveState(outState: Bundle) {
        outState.putParcelableArrayList(
            KEY_ENTRIES,
            ArrayList(stack.map(::screenBundle)),
        )
    }

    fun restoreState(savedState: Bundle?) {
        if (savedState == null) return
        val entries = savedState.getParcelableArrayList(KEY_ENTRIES, Bundle::class.java)
            ?: return
        if (entries.isEmpty()) return
        val screens = entries.map { it.toScreen() ?: return }
        if (screens.first() != Screen.Home) return
        stack.clear()
        stack.addAll(screens)
    }

    private fun screenBundle(screen: Screen): Bundle = Bundle().apply {
        when (screen) {
            Screen.Home -> putString(KEY_TYPE, TYPE_HOME)
            Screen.NowPlaying -> putString(KEY_TYPE, TYPE_NOW_PLAYING)
            Screen.NowPlayingMore -> putString(KEY_TYPE, TYPE_NOW_PLAYING_MORE)
            Screen.SpeedPicker -> putString(KEY_TYPE, TYPE_SPEED_PICKER)
            Screen.SleepPicker -> putString(KEY_TYPE, TYPE_SLEEP_PICKER)
            Screen.Queue -> putString(KEY_TYPE, TYPE_QUEUE)
            is Screen.Show -> {
                putString(KEY_TYPE, TYPE_SHOW)
                putString(KEY_PODCAST_ID, screen.podcastId)
            }
            is Screen.Episode -> {
                putString(KEY_TYPE, TYPE_EPISODE)
                putString(KEY_EPISODE_ID, screen.episodeId)
            }
            is Screen.Chapters -> {
                putString(KEY_TYPE, TYPE_CHAPTERS)
                putString(KEY_EPISODE_ID, screen.episodeId)
            }
            is Screen.Links -> {
                putString(KEY_TYPE, TYPE_LINKS)
                putString(KEY_EPISODE_ID, screen.episodeId)
            }
            Screen.Search -> putString(KEY_TYPE, TYPE_SEARCH)
            is Screen.Preview -> {
                putString(KEY_TYPE, TYPE_PREVIEW)
                putString(KEY_FEED_URL, screen.args.feedUrl)
                if (screen.args.title != null) putString(KEY_TITLE, screen.args.title)
                if (screen.args.author != null) putString(KEY_AUTHOR, screen.args.author)
                if (screen.args.artworkUrl != null) putString(KEY_ARTWORK_URL, screen.args.artworkUrl)
                if (screen.args.genre != null) putString(KEY_GENRE, screen.args.genre)
                if (screen.args.trackCount != null) putInt(KEY_TRACK_COUNT, screen.args.trackCount)
            }
            Screen.Subscriptions -> putString(KEY_TYPE, TYPE_SUBSCRIPTIONS)
            Screen.Downloads -> putString(KEY_TYPE, TYPE_DOWNLOADS)
            is Screen.DownloadsMore -> {
                putString(KEY_TYPE, TYPE_DOWNLOADS_MORE)
                if (screen.episodeId != null) putString(KEY_EPISODE_ID, screen.episodeId)
            }
            Screen.More -> putString(KEY_TYPE, TYPE_MORE)
            Screen.Settings -> putString(KEY_TYPE, TYPE_SETTINGS)
            Screen.Stats -> putString(KEY_TYPE, TYPE_STATS)
            Screen.Licences -> putString(KEY_TYPE, TYPE_LICENCES)
            is Screen.LicenceText -> {
                putString(KEY_TYPE, TYPE_LICENCE_TEXT)
                putString(KEY_LICENCE_ID, screen.licenceId)
            }
            Screen.AddUrl -> putString(KEY_TYPE, TYPE_ADD_URL)
            is Screen.ShowMore -> {
                putString(KEY_TYPE, TYPE_SHOW_MORE)
                putString(KEY_PODCAST_ID, screen.podcastId)
            }
            is Screen.QueueMore -> {
                putString(KEY_TYPE, TYPE_QUEUE_MORE)
                if (screen.episodeId != null) putString(KEY_EPISODE_ID, screen.episodeId)
            }
        }
    }

    private fun Bundle.toScreen(): Screen? = when (getString(KEY_TYPE)) {
        TYPE_HOME -> Screen.Home
        TYPE_NOW_PLAYING -> Screen.NowPlaying
        TYPE_NOW_PLAYING_MORE -> Screen.NowPlayingMore
        TYPE_SPEED_PICKER -> Screen.SpeedPicker
        TYPE_SLEEP_PICKER -> Screen.SleepPicker
        TYPE_QUEUE -> Screen.Queue
        TYPE_SHOW -> getString(KEY_PODCAST_ID)?.let(Screen::Show)
        TYPE_EPISODE -> getString(KEY_EPISODE_ID)?.let(Screen::Episode)
        TYPE_CHAPTERS -> getString(KEY_EPISODE_ID)?.let(Screen::Chapters)
        TYPE_LINKS -> getString(KEY_EPISODE_ID)?.let(Screen::Links)
        TYPE_SEARCH -> Screen.Search
        TYPE_PREVIEW -> {
            val feedUrl = getString(KEY_FEED_URL) ?: return null
            Screen.Preview(
                PreviewArgs(
                    feedUrl = feedUrl,
                    title = getString(KEY_TITLE),
                    author = getString(KEY_AUTHOR),
                    artworkUrl = getString(KEY_ARTWORK_URL),
                    genre = getString(KEY_GENRE),
                    trackCount = if (containsKey(KEY_TRACK_COUNT)) getInt(KEY_TRACK_COUNT) else null,
                ),
            )
        }
        TYPE_SUBSCRIPTIONS -> Screen.Subscriptions
        TYPE_DOWNLOADS -> Screen.Downloads
        TYPE_DOWNLOADS_MORE -> Screen.DownloadsMore(getString(KEY_EPISODE_ID))
        TYPE_MORE -> Screen.More
        TYPE_SETTINGS -> Screen.Settings
        TYPE_STATS -> Screen.Stats
        TYPE_LICENCES -> Screen.Licences
        TYPE_LICENCE_TEXT -> getString(KEY_LICENCE_ID)?.let(Screen::LicenceText)
        TYPE_ADD_URL -> Screen.AddUrl
        TYPE_SHOW_MORE -> getString(KEY_PODCAST_ID)?.let(Screen::ShowMore)
        TYPE_QUEUE_MORE -> Screen.QueueMore(getString(KEY_EPISODE_ID))
        else -> null
    }

    private companion object {
        const val KEY_ENTRIES = "podcasts.nav.entries"
        const val KEY_TYPE = "type"
        const val KEY_PODCAST_ID = "podcastId"
        const val KEY_EPISODE_ID = "episodeId"
        const val KEY_LICENCE_ID = "licenceId"
        const val KEY_FEED_URL = "feedUrl"
        const val KEY_TITLE = "title"
        const val KEY_AUTHOR = "author"
        const val KEY_ARTWORK_URL = "artworkUrl"
        const val KEY_GENRE = "genre"
        const val KEY_TRACK_COUNT = "trackCount"

        const val TYPE_HOME = "home"
        const val TYPE_NOW_PLAYING = "now_playing"
        const val TYPE_NOW_PLAYING_MORE = "now_playing_more"
        const val TYPE_SPEED_PICKER = "speed_picker"
        const val TYPE_SLEEP_PICKER = "sleep_picker"
        const val TYPE_QUEUE = "queue"
        const val TYPE_SHOW = "show"
        const val TYPE_EPISODE = "episode"
        const val TYPE_CHAPTERS = "chapters"
        const val TYPE_LINKS = "links"
        const val TYPE_SEARCH = "search"
        const val TYPE_PREVIEW = "preview"
        const val TYPE_SUBSCRIPTIONS = "subscriptions"
        const val TYPE_DOWNLOADS = "downloads"
        const val TYPE_DOWNLOADS_MORE = "downloads_more"
        const val TYPE_MORE = "more"
        const val TYPE_SETTINGS = "settings"
        const val TYPE_STATS = "stats"
        const val TYPE_LICENCES = "licences"
        const val TYPE_LICENCE_TEXT = "licence_text"
        const val TYPE_ADD_URL = "add_url"
        const val TYPE_SHOW_MORE = "show_more"
        const val TYPE_QUEUE_MORE = "queue_more"
    }
}
