package com.crowleysimon.podcasts.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.crowleysimon.family.ui.theme.FamilyAccent
import com.crowleysimon.family.ui.theme.FamilyTheme
import com.crowleysimon.family.ui.theme.familyDarkColorScheme
import com.crowleysimon.family.ui.theme.familyLightColorScheme

val PodcastsAccent = FamilyAccent(
    lightPrimary = Color(0xFF8B3BC4),
    lightOnPrimary = Color(0xFFFFFFFF),
    lightPrimaryContainer = Color(0xFFF2DFFF),
    lightOnPrimaryContainer = Color(0xFF3B0E5C),
    darkPrimary = Color(0xFFD8A7FF),
    darkOnPrimary = Color(0xFF2B0945),
    darkPrimaryContainer = Color(0xFF471E66),
    darkOnPrimaryContainer = Color(0xFFEBD1FF),
)

@Immutable
data class PodcastsAccents(val success: Color)

internal val PodcastsDarkAccents = PodcastsAccents(success = Color(0xFF7DDBA0))
internal val PodcastsLightAccents = PodcastsAccents(success = Color(0xFF1E6B3A))

val LocalPodcastsAccents = staticCompositionLocalOf { PodcastsDarkAccents }

fun podcastsAccents(darkTheme: Boolean): PodcastsAccents =
    if (darkTheme) PodcastsDarkAccents else PodcastsLightAccents

fun podcastsColorScheme(darkTheme: Boolean): ColorScheme =
    if (darkTheme) {
        familyDarkColorScheme(PodcastsAccent).copy(
            secondary = Color(0xFF7FCFC0),
            onSecondary = Color(0xFF00382F),
            secondaryContainer = Color(0xFF155046),
            onSecondaryContainer = Color(0xFF9BEFDF),
            tertiary = Color(0xFFF2A08C),
            onTertiary = Color(0xFF4A1408),
            tertiaryContainer = Color(0xFF6B2A1A),
            onTertiaryContainer = Color(0xFFFFDAD0),
        )
    } else {
        familyLightColorScheme(PodcastsAccent).copy(
            secondary = Color(0xFF175247),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFB8F0E2),
            onSecondaryContainer = Color(0xFF002019),
            tertiary = Color(0xFF9C4A33),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFFFDAD0),
            onTertiaryContainer = Color(0xFF3A0B00),
        )
    }

@Composable
fun PodcastsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalPodcastsAccents provides podcastsAccents(darkTheme)) {
        FamilyTheme(
            accent = PodcastsAccent,
            darkTheme = darkTheme,
            colorSchemeOverride = { podcastsColorScheme(darkTheme) },
            content = content,
        )
    }
}
