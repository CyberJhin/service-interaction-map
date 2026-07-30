package com.servicegraph.parsing.archive

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SafeZipExtractorTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `extracts regular files`() {
        val zip = archive("service/config.yaml" to "spring: {}")
        val target = temp.resolve("output")

        SafeZipExtractor().extract(zip, target)

        assertThat(Files.readString(target.resolve("service/config.yaml"))).isEqualTo("spring: {}")
    }

    @Test
    fun `rejects path traversal without writing outside target`() {
        val zip = archive("../escaped.txt" to "bad")
        val target = temp.resolve("output")

        val error = runCatching { SafeZipExtractor().extract(zip, target) }.exceptionOrNull()

        val archiveError = requireNotNull(error)
        assertThat(archiveError as Any).isInstanceOf<InvalidArchiveException>()
        assertThat((archiveError as InvalidArchiveException).code).isEqualTo("ZIP_PATH_TRAVERSAL")
        assertThat(temp.resolve("escaped.txt").toFile().exists()).isFalse()
    }

    @Test
    fun `enforces file count`() {
        val zip = archive("one.txt" to "1", "two.txt" to "2")

        val error = runCatching {
            SafeZipExtractor(ArchiveLimits(maxFiles = 1)).extract(zip, temp.resolve("output"))
        }.exceptionOrNull()

        val archiveError = requireNotNull(error)
        assertThat(archiveError as Any).isInstanceOf<InvalidArchiveException>()
        assertThat((archiveError as InvalidArchiveException).code).isEqualTo("TOO_MANY_FILES")
    }

    @Test
    fun `enforces archive depth`() {
        val zip = archive("one/two/three/config.yaml" to "spring: {}")

        val error = runCatching {
            SafeZipExtractor(ArchiveLimits(maxDepth = 2)).extract(zip, temp.resolve("output"))
        }.exceptionOrNull()

        assertThat((requireNotNull(error) as InvalidArchiveException).code).isEqualTo("ARCHIVE_TOO_DEEP")
    }

    @Test
    fun `rejects suspicious compression ratio`() {
        val zip = archive("large.txt" to "0".repeat(100_000))

        val error = runCatching {
            SafeZipExtractor(
                ArchiveLimits(maxCompressionRatio = 2, maxExtractedBytes = 200_000),
            ).extract(zip, temp.resolve("output"))
        }.exceptionOrNull()

        assertThat((requireNotNull(error) as InvalidArchiveException).code).isEqualTo("ZIP_BOMB_DETECTED")
    }

    private fun archive(vararg entries: Pair<String, String>): Path {
        val zip = temp.resolve("input-${entries.size}-${System.nanoTime()}.zip")
        ZipOutputStream(Files.newOutputStream(zip)).use { output ->
            entries.forEach { (name, content) ->
                output.putNextEntry(ZipEntry(name))
                output.write(content.toByteArray())
                output.closeEntry()
            }
        }
        return zip
    }
}
