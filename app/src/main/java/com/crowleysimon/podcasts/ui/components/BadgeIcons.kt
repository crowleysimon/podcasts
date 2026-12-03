package com.crowleysimon.podcasts.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal val DownloadedBadge: ImageVector = ImageVector.Builder(
    name = "DownloadedBadge",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(10.8f, 3f)
        horizontalLineTo(13.2f)
        verticalLineTo(11f)
        horizontalLineTo(10.8f)
        close()
        moveTo(6f, 9.6f)
        horizontalLineTo(18f)
        lineTo(12f, 16.6f)
        close()
        moveTo(5f, 18.4f)
        horizontalLineTo(19f)
        verticalLineTo(20.6f)
        horizontalLineTo(5f)
        close()
    }
}.build()

internal val DownloadingBadge: ImageVector = ImageVector.Builder(
    name = "DownloadingBadge",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(5.5f, 3f)
        horizontalLineTo(18.5f)
        verticalLineTo(5.4f)
        horizontalLineTo(5.5f)
        close()
        moveTo(5.5f, 18.6f)
        horizontalLineTo(18.5f)
        verticalLineTo(21f)
        horizontalLineTo(5.5f)
        close()
        moveTo(7.4f, 6.8f)
        horizontalLineTo(16.6f)
        lineTo(12f, 12f)
        close()
        moveTo(7.4f, 17.2f)
        horizontalLineTo(16.6f)
        lineTo(12f, 12f)
        close()
    }
}.build()

internal val DownloadFailedBadge: ImageVector = ImageVector.Builder(
    name = "DownloadFailedBadge",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(10.7f, 3f)
        horizontalLineTo(13.3f)
        verticalLineTo(13.8f)
        horizontalLineTo(10.7f)
        close()
        moveTo(10.7f, 16.6f)
        horizontalLineTo(13.3f)
        verticalLineTo(19.2f)
        horizontalLineTo(10.7f)
        close()
    }
}.build()

internal val PlayedBadge: ImageVector = ImageVector.Builder(
    name = "PlayedBadge",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(9.5f, 17.9f)
        lineTo(4.3f, 12.7f)
        lineTo(6.1f, 10.9f)
        lineTo(9.5f, 14.3f)
        lineTo(17.9f, 5.9f)
        lineTo(19.7f, 7.7f)
        close()
    }
}.build()

internal val QueuedBadge: ImageVector = ImageVector.Builder(
    name = "QueuedBadge",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(3f, 4.4f)
        horizontalLineTo(13f)
        verticalLineTo(6.8f)
        horizontalLineTo(3f)
        close()
        moveTo(3f, 10.8f)
        horizontalLineTo(13f)
        verticalLineTo(13.2f)
        horizontalLineTo(3f)
        close()
        moveTo(3f, 17.2f)
        horizontalLineTo(13f)
        verticalLineTo(19.6f)
        horizontalLineTo(3f)
        close()
        moveTo(15.2f, 7.6f)
        lineTo(21.2f, 12f)
        lineTo(15.2f, 16.4f)
        close()
    }
}.build()

internal val NowPlayingBadge: ImageVector = ImageVector.Builder(
    name = "NowPlayingBadge",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(7f, 4.5f)
        lineTo(19f, 12f)
        lineTo(7f, 19.5f)
        close()
    }
}.build()

internal val NowPlayingPausedBadge: ImageVector = ImageVector.Builder(
    name = "NowPlayingPausedBadge",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(8f, 4.5f)
        horizontalLineTo(10.8f)
        verticalLineTo(19.5f)
        horizontalLineTo(8f)
        close()
        moveTo(13.2f, 4.5f)
        horizontalLineTo(16f)
        verticalLineTo(19.5f)
        horizontalLineTo(13.2f)
        close()
    }
}.build()
