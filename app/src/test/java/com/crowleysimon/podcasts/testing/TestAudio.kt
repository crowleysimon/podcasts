package com.crowleysimon.podcasts.testing

import android.content.Context
import java.io.File

private val toneFile: File
    get() = File("src/test/resources/test-tone.mp3")

fun writeTestTone(context: Context): File {
    val file = File(context.filesDir, "test-tone.mp3")
    toneFile.inputStream().use { input -> file.outputStream().use(input::copyTo) }
    return file
}

fun writeSilenceWav(context: Context, name: String, seconds: Int): File {
    val file = File(context.filesDir, name)
    val sampleRate = 8_000
    val dataSize = sampleRate * seconds * 2
    fun Int.leBytes(): ByteArray = byteArrayOf(
        (this and 0xFF).toByte(),
        ((this shr 8) and 0xFF).toByte(),
        ((this shr 16) and 0xFF).toByte(),
        ((this shr 24) and 0xFF).toByte(),
    )
    file.outputStream().use { out ->
        out.write("RIFF".toByteArray())
        out.write((36 + dataSize).leBytes())
        out.write("WAVEfmt ".toByteArray())
        out.write(16.leBytes())
        out.write(byteArrayOf(1, 0, 1, 0))
        out.write(sampleRate.leBytes())
        out.write((sampleRate * 2).leBytes())
        out.write(byteArrayOf(2, 0, 16, 0))
        out.write("data".toByteArray())
        out.write(dataSize.leBytes())
        out.write(ByteArray(dataSize))
    }
    return file
}
