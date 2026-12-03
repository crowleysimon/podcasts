package com.crowleysimon.podcasts.ui.nav

import com.crowleysimon.podcasts.feed.ParsedPodcast

data class PreviewArgs(
    val feedUrl: String,
    val title: String? = null,
    val author: String? = null,
    val artworkUrl: String? = null,
    val genre: String? = null,
    val trackCount: Int? = null,
    val parsed: ParsedPodcast? = null,
)

sealed interface Screen {
    data object Home : Screen
    data object NowPlaying : Screen
    data object NowPlayingMore : Screen
    data object SpeedPicker : Screen
    data object SleepPicker : Screen
    data object Queue : Screen
    data class Show(val podcastId: String) : Screen
    data class Episode(val episodeId: String) : Screen
    data class Chapters(val episodeId: String) : Screen
    data class Links(val episodeId: String) : Screen
    data object Search : Screen
    data class Preview(val args: PreviewArgs) : Screen
    data object Subscriptions : Screen
    data object Downloads : Screen
    data class DownloadsMore(val episodeId: String?) : Screen
    data object More : Screen
    data object Settings : Screen
    data object Stats : Screen
    data object Licences : Screen
    data class LicenceText(val licenceId: String) : Screen
    data object AddUrl : Screen
    data class ShowMore(val podcastId: String) : Screen
    data class QueueMore(val episodeId: String?) : Screen
}

/**
 * Stable key for per-entry saveable state (focus/selection memory). Two visits to
 * the same screen instance (same type and arguments) share state; Now Playing is
 * intentionally excluded from restoration by keeping its selection in plain
 * `remember` (see NowPlayingScreen).
 */
fun Screen.saveKey(): String = when (this) {
    Screen.Home -> "home"
    Screen.NowPlaying -> "nowplaying"
    Screen.NowPlayingMore -> "nowplaying-more"
    Screen.SpeedPicker -> "speed-picker"
    Screen.SleepPicker -> "sleep-picker"
    Screen.Queue -> "queue"
    is Screen.Show -> "show:$podcastId"
    is Screen.Episode -> "episode:$episodeId"
    is Screen.Chapters -> "chapters:$episodeId"
    is Screen.Links -> "links:$episodeId"
    Screen.Search -> "search"
    is Screen.Preview -> "preview:${args.feedUrl}"
    Screen.Subscriptions -> "subscriptions"
    Screen.Downloads -> "downloads"
    is Screen.DownloadsMore -> "downloads-more:$episodeId"
    Screen.More -> "more"
    Screen.Settings -> "settings"
    Screen.Stats -> "stats"
    Screen.Licences -> "licences"
    is Screen.LicenceText -> "licence-text:$licenceId"
    Screen.AddUrl -> "add-url"
    is Screen.ShowMore -> "show-more:$podcastId"
    is Screen.QueueMore -> "queue-more:$episodeId"
}
