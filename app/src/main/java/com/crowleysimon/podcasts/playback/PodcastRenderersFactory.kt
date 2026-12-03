package com.crowleysimon.podcasts.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory

@OptIn(UnstableApi::class)
open class PodcastRenderersFactory(context: Context) : DefaultRenderersFactory(context)
