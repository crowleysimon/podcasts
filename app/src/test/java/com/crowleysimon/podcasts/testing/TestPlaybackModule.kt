package com.crowleysimon.podcasts.testing

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.PlaybackLooperProvider
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.crowleysimon.podcasts.di.PlaybackModule
import com.crowleysimon.podcasts.playback.PodcastRenderersFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.nio.ByteBuffer
import javax.inject.Singleton

@OptIn(UnstableApi::class)
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [PlaybackModule::class])
object TestPlaybackModule {
    @Provides
    @Singleton
    fun provideRenderersFactory(@ApplicationContext context: Context): PodcastRenderersFactory =
        object : PodcastRenderersFactory(context) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                .setAudioOutputProvider(
                    PacedAudioOutputProvider(
                        AudioTrackAudioOutputProvider.Builder(context).build(),
                    ),
                )
                .build()
        }

    @Provides
    @Singleton
    fun providePlaybackLooperProvider(): PlaybackLooperProvider =
        TestPlaybackLooper.looper?.let { PlaybackLooperProvider(it) } ?: PlaybackLooperProvider()
}

@OptIn(UnstableApi::class)
private class PacedAudioOutputProvider(
    private val delegate: AudioOutputProvider,
) : AudioOutputProvider by delegate {
    override fun getAudioOutput(config: AudioOutputProvider.OutputConfig): AudioOutput =
        PacedAudioOutput(delegate.getAudioOutput(config), config)
}

/**
 * Robolectric's `ShadowAudioTrack` accepts unlimited bytes on every non-blocking
 * `write` and reports `numBytesReceived / frameSize` as the playback head. For
 * PCM WAV media (`MediaCodecRenderer.bypassRender`), that drains an entire 60 s
 * file into `ShadowAudioTrack` in a single `doSomeWork` tick as soon as the
 * loader thread finishes reading it from disk, jumping the reported position
 * straight to EOF.
 *
 * Wrapping the `AudioOutput` paces both buffer acceptance and playhead position
 * against Robolectric's virtual `SystemClock.elapsedRealtime()` (advanced by
 * `PlaybackServiceRule.pumpUntil`), while still delegating writes and lifecycle
 * calls to the underlying `AudioTrackAudioOutput`.
 */
@OptIn(UnstableApi::class)
private class PacedAudioOutput(
    private val delegate: AudioOutput,
    config: AudioOutputProvider.OutputConfig,
) : AudioOutput by delegate {
    private val pcmFrameSize: Int = if (Util.isEncodingLinearPcm(config.encoding)) {
        Util.getPcmFrameSize(config.encoding, Integer.bitCount(config.channelMask))
    } else {
        1
    }
    private var writtenFrames: Long = 0L
    private var anchorPositionUs: Long = 0L
    private var anchorRealtimeMs: Long = SystemClock.elapsedRealtime()
    private var playing: Boolean = false
    private var speed: Float = 1.0f

    private fun advancePositionNow(): Long {
        // Keep the underlying tracker's listener callbacks (e.g. onPositionAdvancing) alive.
        runCatching { delegate.positionUs }
        val nowMs = SystemClock.elapsedRealtime()
        if (playing && nowMs > anchorRealtimeMs) {
            val deltaUs = ((nowMs - anchorRealtimeMs) * 1_000L * speed).toLong()
            val maxPositionUs = writtenFrames * 1_000_000L / delegate.sampleRate
            anchorPositionUs = (anchorPositionUs + deltaUs).coerceAtMost(maxPositionUs)
        }
        anchorRealtimeMs = nowMs
        return anchorPositionUs
    }

    override fun getPositionUs(): Long = advancePositionNow()

    override fun play() {
        advancePositionNow()
        playing = true
        delegate.play()
    }

    override fun pause() {
        advancePositionNow()
        playing = false
        delegate.pause()
    }

    override fun stop() {
        advancePositionNow()
        delegate.stop()
    }

    override fun flush() {
        writtenFrames = 0L
        anchorPositionUs = 0L
        anchorRealtimeMs = SystemClock.elapsedRealtime()
        delegate.flush()
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        advancePositionNow()
        speed = playbackParameters.speed
        delegate.playbackParameters = playbackParameters
    }

    override fun write(
        buffer: ByteBuffer,
        encodedAccessUnitCount: Int,
        presentationTimeUs: Long,
    ): Boolean {
        val posUs = advancePositionNow()
        val playedFrames = posUs * delegate.sampleRate / 1_000_000L
        if (writtenFrames - playedFrames >= delegate.bufferSizeInFrames) {
            return false
        }
        val before = buffer.remaining()
        val completed = delegate.write(buffer, encodedAccessUnitCount, presentationTimeUs)
        val writtenBytes = before - buffer.remaining()
        if (writtenBytes > 0 && pcmFrameSize > 0) {
            writtenFrames += writtenBytes / pcmFrameSize
        }
        return completed
    }
}
