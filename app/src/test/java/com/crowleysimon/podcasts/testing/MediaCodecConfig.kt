package com.crowleysimon.podcasts.testing

import androidx.media3.test.utils.robolectric.RandomizedMp3Decoder
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import org.robolectric.shadows.ShadowMediaCodec

fun testMp3CodecConfig(): ShadowMediaCodecConfig =
    ShadowMediaCodecConfig.withNoDefaultSupportedCodecs().apply {
        addCodec(
            ShadowMediaCodecConfig.CODEC_INFO_MPEG,
            false,
            ShadowMediaCodec.CodecConfig(5120, 5120, RandomizedMp3Decoder()),
        )
    }
