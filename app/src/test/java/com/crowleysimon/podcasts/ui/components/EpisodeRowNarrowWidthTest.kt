package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.FocusableRow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Home row at the narrow end of the supported range. At 200dp the fixed
 * pieces (FocusableRow's 6dp + 10dp padding per side, EpisodeRow's 48dp
 * artwork and its 12dp gap) left the title column ~108dp, so the title broke
 * to one word per line and the metadata line's trailing segment was squeezed
 * and wrapped, with no ellipsis to show it. These tests pin the width-aware
 * geometry: below ~240dp the artwork and row padding shrink so the column
 * keeps at least 120dp and the metadata stays on one line; at 385dp the row
 * keeps exactly the geometry the probe already had.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EpisodeRowNarrowWidthTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the title column keeps at least 120dp at 200dp`() {
        setRow(width = 200.dp)

        val titleColumn = composeRule
            .onNodeWithTag("episode-title-column", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        // 200 - 2*6 outer - 2*6 inner - (40 artwork + 8 gap) = 128dp; the
        // fixed 108dp this replaces fails the floor.
        assertTrue(
            "title column was ${titleColumn.width} wide inside a 200dp row",
            titleColumn.width >= 120.dp,
        )
    }

    @Test
    fun `the artwork shrinks to 40dp at 200dp`() {
        setRow(width = 200.dp)

        val artwork = composeRule
            .onNodeWithTag("episode-artwork", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertEquals(40f, artwork.height.value, 1f)
    }

    @Test
    fun `every metadata segment stays on one line inside the row at 200dp`() {
        setRow(width = 200.dp)

        val row = composeRule
            .onNodeWithTag("episode-row", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        listOf("4d", "<1m left", "4:34").forEach { segment ->
            val node = composeRule
                .onNodeWithText(segment, substring = true, useUnmergedTree = true)
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue(
                "\"$segment\" escaped the row: $bounds vs $row",
                bounds.left >= row.left && bounds.right <= row.right,
            )
            // One labelSmall line is 16dp; a squeezed segment wraps to 32dp.
            assertTrue(
                "\"$segment\" wrapped to a ${bounds.height} line",
                bounds.height < 24.dp,
            )
        }
    }

    @Test
    fun `a 385dp row keeps the wide geometry`() {
        setRow(width = 385.dp)

        val artwork = composeRule
            .onNodeWithTag("episode-artwork", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertEquals(48f, artwork.height.value, 1f)

        val titleColumn = composeRule
            .onNodeWithTag("episode-title-column", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        // 385 - 2*8 outer - 2*12 inner - 48 artwork - 12 gap = 285dp with family-ui FocusableRow.
        assertEquals(285f, titleColumn.width.value, 1f)
    }

    private fun setRow(width: Dp) {
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(width)) {
                    EpisodeRow(
                        item = EpisodeListItem(
                            episode = EPISODE,
                            podcastTitle = "Podnews Daily - podcast industry and podcasting",
                            podcastImageUrl = null,
                            queued = false,
                        ),
                        focused = false,
                        now = NOW,
                        onClick = {},
                    )
                }
            }
        }
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
        const val DAY_MS = 86_400_000L

        val EPISODE = EpisodeEntity(
            id = "narrow-e1",
            podcastId = "p1",
            guid = "narrow-e1",
            title = "Apple Podcasts algorithm drops country-specific curation",
            descriptionHtml = null,
            link = null,
            audioUrl = "https://example.com/e1.mp3",
            audioLengthBytes = null,
            audioMimeType = null,
            durationSeconds = 274,
            publishedAt = NOW - 4 * DAY_MS,
            imageUrl = null,
            seasonNumber = null,
            episodeNumber = null,
            chaptersUrl = null,
            played = false,
            playedAt = null,
            playbackPositionMs = 240_000,
            lastPlayedAt = null,
            speedOverride = null,
            downloadState = "NONE",
            downloadPath = null,
            downloadedBytes = 0,
            downloadTotalBytes = null,
            downloadError = null,
            firstSeenAt = NOW,
            updatedAt = NOW,
        )
    }
}
