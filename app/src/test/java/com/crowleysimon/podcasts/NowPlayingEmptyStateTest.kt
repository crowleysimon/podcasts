package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.screens.nowplaying.NowPlayingScreen
import com.crowleysimon.podcasts.ui.screens.nowplaying.NowPlayingViewModel
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.NowPlayingEmptyStateRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class NowPlayingEmptyStateTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = NowPlayingEmptyStateRobot()

    @Inject
    lateinit var episodes: EpisodeRepository

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var chapters: ChapterRepository

    @Inject
    lateinit var queue: QueueRepository

    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var enqueuer: DownloadEnqueuer

    @Inject
    lateinit var settings: SettingsStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var connection: PlaybackConnection

    @Before
    fun setUp() {
        hiltRule.inject()
        connection = object : PlaybackConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
        ) {
            override val state: StateFlow<PlayerState> = MutableStateFlow(PlayerState())
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun stoppedPlaybackShowsTheEmptyStateInsteadOfABlankScreen() {
        val viewModel = NowPlayingViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = chapters,
            queue = queue,
            downloads = downloads,
            enqueuer = enqueuer,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            connection = connection,
            settings = settings,
        )
        val navigator = Navigator()

        robot.setContent {
            MaterialTheme {
                NowPlayingScreen(
                    navigator = navigator,
                    controller = AppController(navigator),
                    viewModel = viewModel,
                )
            }
        }

        robot.assertTextDisplayed("Nothing is playing")
        robot.assertTextAbsent("Back")
        robot.assertTagAbsent("hint-bar")
    }
}
