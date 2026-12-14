package com.crowleysimon.podcasts.ui.nav

import android.os.Bundle
import android.os.Parcel
import com.crowleysimon.podcasts.feed.ParsedPodcast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NavigatorTest {
    @Test
    fun saveAndRestoreRoundTripsAllScreenVariants() {
        val original = Navigator()
        val pushed = listOf(
            Screen.NowPlaying,
            Screen.NowPlayingMore,
            Screen.SpeedPicker,
            Screen.SleepPicker,
            Screen.Queue,
            Screen.Show("pod-1"),
            Screen.Episode("ep-1"),
            Screen.Chapters("ep-1"),
            Screen.Links("ep-1"),
            Screen.Search,
            Screen.Preview(
                PreviewArgs(
                    feedUrl = "https://example.com/feed.xml",
                    title = "Example Pod",
                    author = "Host",
                    artworkUrl = "https://example.com/art.png",
                    genre = "Tech",
                    trackCount = 42,
                ),
            ),
            Screen.Preview(
                PreviewArgs(feedUrl = "https://example.com/minimal.xml"),
            ),
            Screen.Subscriptions,
            Screen.Downloads,
            Screen.DownloadsMore("ep-2"),
            Screen.DownloadsMore(null),
            Screen.More,
            Screen.Settings,
            Screen.Stats,
            Screen.Licences,
            Screen.LicenceText("apache-2.0"),
            Screen.AddUrl,
            Screen.ShowMore("pod-2"),
            Screen.QueueMore("ep-3"),
            Screen.QueueMore(null),
        )
        pushed.forEach(original::push)

        val bundle = parcelRoundTrip(Bundle().also(original::saveState))

        val restored = Navigator()
        restored.restoreState(bundle)

        val expectedFromTop = pushed.reversed() + Screen.Home
        for ((index, screen) in expectedFromTop.withIndex()) {
            assertEquals(screen, restored.current)
            if (index < expectedFromTop.lastIndex) {
                assertTrue(restored.pop())
            } else {
                assertFalse(restored.canGoBack)
            }
        }
    }

    @Test
    fun saveAndRestoreDropsTransientParsedPodcastFromPreviewArgs() {
        val original = Navigator()
        original.push(Screen.AddUrl)
        original.push(
            Screen.Preview(
                PreviewArgs(
                    feedUrl = "https://example.com/feed.xml",
                    title = "Parsed Show",
                    author = "Author",
                    artworkUrl = "https://example.com/art.png",
                    genre = "News",
                    trackCount = 10,
                    parsed = ParsedPodcast(
                        title = "Parsed Show",
                        author = "Author",
                        descriptionHtml = "<p>Desc</p>",
                        imageUrl = "https://example.com/art.png",
                        siteUrl = "https://example.com",
                        episodes = emptyList(),
                    ),
                ),
            ),
        )

        val bundle = parcelRoundTrip(Bundle().also(original::saveState))

        val restored = Navigator()
        restored.restoreState(bundle)

        assertEquals(
            Screen.Preview(
                PreviewArgs(
                    feedUrl = "https://example.com/feed.xml",
                    title = "Parsed Show",
                    author = "Author",
                    artworkUrl = "https://example.com/art.png",
                    genre = "News",
                    trackCount = 10,
                    parsed = null,
                ),
            ),
            restored.current,
        )
        assertTrue(restored.pop())
        assertEquals(Screen.AddUrl, restored.current)
    }

    @Test
    fun nullOrEmptyBundleLeavesNavigatorAtHome() {
        val fromNull = Navigator()
        fromNull.restoreState(null)
        assertEquals(Screen.Home, fromNull.current)
        assertFalse(fromNull.canGoBack)

        val fromEmpty = Navigator()
        fromEmpty.restoreState(Bundle())
        assertEquals(Screen.Home, fromEmpty.current)
        assertFalse(fromEmpty.canGoBack)

        val fromEmptyList = Navigator()
        fromEmptyList.restoreState(
            Bundle().apply {
                putParcelableArrayList("podcasts.nav.entries", arrayListOf<Bundle>())
            },
        )
        assertEquals(Screen.Home, fromEmptyList.current)
        assertFalse(fromEmptyList.canGoBack)
    }

    @Test
    fun malformedBundleFallsBackToHome() {
        val wrongRoot = Bundle().apply {
            putParcelableArrayList(
                "podcasts.nav.entries",
                arrayListOf(Bundle().apply { putString("type", "settings") }),
            )
        }
        val restoredWrongRoot = Navigator()
        restoredWrongRoot.restoreState(wrongRoot)
        assertEquals(Screen.Home, restoredWrongRoot.current)
        assertFalse(restoredWrongRoot.canGoBack)

        val unknownType = Bundle().apply {
            putParcelableArrayList(
                "podcasts.nav.entries",
                arrayListOf(
                    Bundle().apply { putString("type", "home") },
                    Bundle().apply { putString("type", "nonexistent_screen") },
                ),
            )
        }
        val restoredUnknown = Navigator()
        restoredUnknown.restoreState(unknownType)
        assertEquals(Screen.Home, restoredUnknown.current)
        assertFalse(restoredUnknown.canGoBack)

        val missingRequiredArg = Bundle().apply {
            putParcelableArrayList(
                "podcasts.nav.entries",
                arrayListOf(
                    Bundle().apply { putString("type", "home") },
                    Bundle().apply { putString("type", "show") },
                ),
            )
        }
        val restoredMissingArg = Navigator()
        restoredMissingArg.restoreState(missingRequiredArg)
        assertEquals(Screen.Home, restoredMissingArg.current)
        assertFalse(restoredMissingArg.canGoBack)
    }

    private fun parcelRoundTrip(bundle: Bundle): Bundle {
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(bundle)
            parcel.setDataPosition(0)
            return parcel.readBundle(javaClass.classLoader)!!
        } finally {
            parcel.recycle()
        }
    }
}
