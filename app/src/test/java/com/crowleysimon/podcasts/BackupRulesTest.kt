package com.crowleysimon.podcasts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Room database holds the subscription list, per-episode playback position,
 * the play queue and listening history. It is excluded from *cloud* backup so
 * that listening history does not end up in the user's Google account unasked.
 *
 * Device transfer stays included: moving to a new phone is a local, deliberate
 * action, and silently dropping the queue across a phone upgrade would be worse
 * than the exposure.
 *
 * The assertions read the source XML rather than restating the intent in
 * Kotlin, so the test fails if the file is edited away. Paths resolve from the
 * module directory, which is where Gradle runs the test task from.
 */
class BackupRulesTest {
    /**
     * Gradle's test working directory is the module dir (podcasts/), so the
     * res files are under app/src/main/res/xml. Walk up until it is found rather
     * than assuming a depth, so this keeps working if the layout changes.
     */
    private fun read(name: String): String {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/res/xml/$name")
            if (candidate.isFile) return candidate.readText()
            dir = dir.parentFile
        }
        error("could not locate app/src/main/res/xml/$name from ${File(".").absolutePath}")
    }

    @Test
    fun `cloud backup excludes the database`() {
        val xml = read("data_extraction_rules.xml")
        val cloud = xml.substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        assertTrue(
            "cloud-backup must exclude the database, got:\n$cloud",
            cloud.contains("<exclude domain=\"database\""),
        )
    }

    @Test
    fun `device transfer keeps the database`() {
        val xml = read("data_extraction_rules.xml")
        val transfer = xml.substringAfter("<device-transfer>").substringBefore("</device-transfer>")
        assertFalse(
            "device-transfer must keep the database so a phone upgrade keeps the " +
                "queue, got:\n$transfer",
            transfer.contains("<exclude domain=\"database\""),
        )
    }

    @Test
    fun `both rules files agree with each other`() {
        // Android 11 and below read backup_rules.xml, 12+ reads
        // data_extraction_rules.xml. If they drift, behaviour silently differs
        // by OS version, which is the worst kind of backup bug.
        val legacy = read("backup_rules.xml")
        val modern = read("data_extraction_rules.xml")
            .substringAfter("<cloud-backup>").substringBefore("</cloud-backup>")
        assertTrue(
            "backup_rules.xml (Android 11 and below) must also exclude the database",
            legacy.contains("<exclude domain=\"database\""),
        )
        assertTrue(
            "the two rules files disagree about the database",
            legacy.contains("<exclude domain=\"database\"") == modern.contains("<exclude domain=\"database\""),
        )
    }

    @Test
    fun `downloads stay excluded everywhere`() {
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = read(name)
            assertTrue("$name must keep excluding downloads", xml.contains("path=\"downloads/\""))
        }
    }

    @Test
    fun `diagnostic logs stay excluded everywhere`() {
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = read(name)
            assertTrue("$name must keep diagnostic logs on-device", xml.contains("path=\"diagnostics/\""))
        }
    }
}
