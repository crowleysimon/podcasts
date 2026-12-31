package com.crowleysimon.podcasts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.ui.nav.saveKey
import com.crowleysimon.podcasts.ui.screens.addurl.AddUrlScreen
import com.crowleysimon.podcasts.ui.screens.chapters.ChaptersScreen
import com.crowleysimon.podcasts.ui.screens.downloads.DownloadsMoreScreen
import com.crowleysimon.podcasts.ui.screens.downloads.DownloadsScreen
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeScreen
import com.crowleysimon.podcasts.ui.screens.home.HomeScreen
import com.crowleysimon.podcasts.ui.screens.links.LinksScreen
import com.crowleysimon.podcasts.ui.screens.licences.LicenceTextScreen
import com.crowleysimon.podcasts.ui.screens.licences.LicencesScreen
import com.crowleysimon.family.ui.theme.FamilyMotion
import com.crowleysimon.podcasts.ui.screens.more.MoreScreen
import com.crowleysimon.podcasts.ui.screens.nowplaying.NowPlayingMoreScreen
import com.crowleysimon.podcasts.ui.screens.nowplaying.NowPlayingScreen
import com.crowleysimon.podcasts.ui.screens.nowplaying.SleepPickerScreen
import com.crowleysimon.podcasts.ui.screens.nowplaying.SpeedPickerScreen
import com.crowleysimon.podcasts.ui.screens.preview.PreviewScreen
import com.crowleysimon.podcasts.ui.screens.queue.QueueMoreScreen
import com.crowleysimon.podcasts.ui.screens.queue.QueueScreen
import com.crowleysimon.podcasts.ui.screens.search.SearchScreen
import com.crowleysimon.podcasts.ui.screens.settings.SettingsScreen
import com.crowleysimon.podcasts.ui.screens.show.ShowMoreScreen
import com.crowleysimon.podcasts.ui.screens.show.ShowScreen
import com.crowleysimon.podcasts.ui.screens.stats.StatsScreen
import com.crowleysimon.podcasts.ui.screens.subscriptions.SubscriptionsScreen

@Composable
fun PodcastsRoot(navigator: Navigator, controller: AppController) {
    BackHandler(enabled = navigator.canGoBack) { navigator.pop() }

    val spatial = FamilyMotion.fastSpec<IntOffset>()
    val effects = FamilyMotion.fastSpec<Float>()
    val stateHolder = rememberSaveableStateHolder()
    // Edge-to-edge is enabled in MainActivity; pad the content once at the
    // root so screens stay inside the status bar, side cutouts and the top of
    // the screen. The bottom (navigation bar) inset is left to the HintBar,
    // whose background owns it so its colour runs all the way down to the
    // bottom of the screen; the Surface stays full-bleed so the bars show the
    // theme background.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
            ),
    ) {
        AnimatedContent(
            targetState = navigator.current,
            transitionSpec = {
                (slideInHorizontally(animationSpec = spatial) { it / 6 } +
                    fadeIn(animationSpec = effects)).togetherWith(
                    slideOutHorizontally(animationSpec = spatial) { -it / 6 } +
                        fadeOut(animationSpec = effects),
                )
            },
            label = "screen",
        ) { screen ->
            stateHolder.SaveableStateProvider(screen.saveKey()) {
                when (screen) {
                Screen.Home -> HomeScreen(
                    navigator = navigator,
                    controller = controller,
                )

                is Screen.Show -> ShowScreen(
                    podcastId = screen.podcastId,
                    navigator = navigator,
                    controller = controller,
                )

                is Screen.ShowMore -> ShowMoreScreen(
                    podcastId = screen.podcastId,
                    onClose = { navigator.pop() },
                    onUnsubscribed = {
                        navigator.pop()
                        navigator.pop()
                    },
                )

                is Screen.Episode -> EpisodeScreen(
                    episodeId = screen.episodeId,
                    navigator = navigator,
                    controller = controller,
                )

                is Screen.Links -> LinksScreen(
                    episodeId = screen.episodeId,
                    onBack = { navigator.pop() },
                )

                is Screen.Chapters -> ChaptersScreen(
                    episodeId = screen.episodeId,
                    onBack = { navigator.pop() },
                    onSeek = { navigator.pop() },
                )

                Screen.NowPlaying -> NowPlayingScreen(
                    navigator = navigator,
                    controller = controller,
                )

                Screen.NowPlayingMore -> NowPlayingMoreScreen(
                    onClose = { navigator.pop() },
                    onOpenPodcast = { podcastId ->
                        navigator.pop()
                        navigator.push(Screen.Show(podcastId))
                    },
                )

                Screen.SpeedPicker -> SpeedPickerScreen(onClose = { navigator.pop() })

                Screen.SleepPicker -> SleepPickerScreen(onClose = { navigator.pop() })

                Screen.Queue -> QueueScreen(
                    navigator = navigator,
                    controller = controller,
                )

                is Screen.QueueMore -> QueueMoreScreen(
                    episodeId = screen.episodeId,
                    navigator = navigator,
                    onClose = { navigator.pop() },
                )

                Screen.Search -> SearchScreen(
                    controller = controller,
                    navigator = navigator,
                    onClose = { navigator.pop() },
                )

                is Screen.Preview -> PreviewScreen(
                    args = screen.args,
                    onOpenShow = { podcastId ->
                        navigator.pop()
                        navigator.push(Screen.Show(podcastId))
                    },
                    onBack = { navigator.pop() },
                )

                Screen.Subscriptions -> SubscriptionsScreen(
                    navigator = navigator,
                    controller = controller,
                )

                Screen.AddUrl -> AddUrlScreen(
                    controller = controller,
                    onPreview = { args -> navigator.replaceTop(Screen.Preview(args)) },
                    onOpenShow = { podcastId ->
                        navigator.pop()
                        navigator.push(Screen.Show(podcastId))
                    },
                    onClose = { navigator.pop() },
                )

                Screen.More -> MoreScreen(
                    onSearch = { navigator.push(Screen.Search) },
                    onQueue = { navigator.push(Screen.Queue) },
                    onSubscriptions = { navigator.push(Screen.Subscriptions) },
                    onDownloads = { navigator.push(Screen.Downloads) },
                    onAddUrl = { navigator.push(Screen.AddUrl) },
                    onSettings = { navigator.push(Screen.Settings) },
                    onClose = { navigator.pop() },
                    controller = controller,
                )

                Screen.Downloads -> DownloadsScreen(
                    navigator = navigator,
                    controller = controller,
                )

                is Screen.DownloadsMore -> DownloadsMoreScreen(
                    episodeId = screen.episodeId,
                    onClose = { navigator.pop() },
                )

                Screen.Settings -> SettingsScreen(
                    onClose = { navigator.pop() },
                    onStats = { navigator.push(Screen.Stats) },
                    onLicences = { navigator.push(Screen.Licences) },
                )

                Screen.Stats -> StatsScreen(onClose = { navigator.pop() })

                Screen.Licences -> LicencesScreen(
                    onOpenLicence = { navigator.push(Screen.LicenceText(it.id)) },
                    onClose = { navigator.pop() },
                )

                is Screen.LicenceText -> LicenceTextScreen(
                    licenceId = screen.licenceId,
                    onClose = { navigator.pop() },
                )
                }
            }
        }
    }
}
