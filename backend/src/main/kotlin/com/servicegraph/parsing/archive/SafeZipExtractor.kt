package com.servicegraph.parsing.archive

import java.io.BufferedInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import kotlin.io.path.exists

class SafeZipExtractor(
    private val limits: ArchiveLimits = ArchiveLimits(),
) {
    fun extract(archive: Path, target: Path) {
        if (Files.size(archive) > limits.maxArchiveBytes) {
            throw InvalidArchiveException("ARCHIVE_TOO_LARGE", "ZIP exceeds ${limits.maxArchiveBytes} bytes")
        }
        Files.createDirectories(target)
        val normalizedTarget = target.toAbsolutePath().normalize()
        var fileCount = 0
        var extractedBytes = 0L
        val compressedBytes = Files.size(archive).coerceAtLeast(1)

        try {
            ZipInputStream(BufferedInputStream(Files.newInputStream(archive))).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val entryName = entry.name.replace('\\', '/')
                    validateEntryName(entryName)
                    val output = normalizedTarget.resolve(entryName).normalize()
                    if (!output.startsWith(normalizedTarget)) {
                        throw InvalidArchiveException("ZIP_PATH_TRAVERSAL", "ZIP entry escapes extraction root")
                    }
                    val depth = normalizedTarget.relativize(output).nameCount
                    if (depth > limits.maxDepth) {
                        throw InvalidArchiveException("ARCHIVE_TOO_DEEP", "ZIP entry depth exceeds ${limits.maxDepth}")
                    }
                    if (entry.isDirectory) {
                        Files.createDirectories(output)
                    } else {
                        fileCount++
                        if (fileCount > limits.maxFiles) {
                            throw InvalidArchiveException("TOO_MANY_FILES", "ZIP contains more than ${limits.maxFiles} files")
                        }
                        Files.createDirectories(output.parent)
                        Files.newOutputStream(
                            output,
                            StandardOpenOption.CREATE_NEW,
                            StandardOpenOption.WRITE,
                        ).use { sink ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val read = zip.read(buffer)
                                if (read < 0) break
                                sink.write(buffer, 0, read)
                                extractedBytes += read
                                if (extractedBytes > limits.maxExtractedBytes) {
                                    throw InvalidArchiveException(
                                        "ZIP_BOMB_DETECTED",
                                        "Extracted content exceeds ${limits.maxExtractedBytes} bytes",
                                    )
                                }
                                if (extractedBytes / compressedBytes > limits.maxCompressionRatio) {
                                    throw InvalidArchiveException(
                                        "ZIP_BOMB_DETECTED",
                                        "ZIP compression ratio exceeds ${limits.maxCompressionRatio}",
                                    )
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (error: ZipException) {
            throw InvalidArchiveException("INVALID_ZIP", error.message ?: "Invalid ZIP archive")
        }
        if (fileCount == 0) {
            throw InvalidArchiveException("EMPTY_ARCHIVE", "ZIP does not contain files")
        }
    }

    fun cleanup(target: Path) {
        if (!target.exists()) return
        Files.walk(target).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }

    private fun validateEntryName(name: String) {
        if (name.isBlank() || name.startsWith("/") || DRIVE_PREFIX.containsMatchIn(name)) {
            throw InvalidArchiveException("INVALID_ARCHIVE_PATH", "ZIP contains an absolute or empty path")
        }
        if (name.split('/').any { it == ".." }) {
            throw InvalidArchiveException("ZIP_PATH_TRAVERSAL", "ZIP contains a parent path segment")
        }
        if (name.indexOf('\u0000') >= 0) {
            throw InvalidArchiveException("INVALID_ARCHIVE_PATH", "ZIP path contains a null byte")
        }
    }

    private companion object {
        val DRIVE_PREFIX = Regex("^[A-Za-z]:")
    }
}
