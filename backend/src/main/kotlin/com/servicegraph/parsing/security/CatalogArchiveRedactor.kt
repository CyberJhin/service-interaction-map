package com.servicegraph.parsing.security

import com.servicegraph.parsing.archive.ArchiveLimits
import com.servicegraph.parsing.archive.InvalidArchiveException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class RedactedArchive(
    val content: ByteArray,
    val redactedValues: Int,
    val omittedMalformedYamlFiles: List<String>,
)

/** Validates the archive while creating the only copy that may be persisted. */
class CatalogArchiveRedactor(
    private val yamlRedactor: YamlSecretRedactor,
    private val limits: ArchiveLimits = ArchiveLimits(),
) {
    fun redact(source: ByteArray): RedactedArchive {
        if (source.size > limits.maxArchiveBytes) {
            throw InvalidArchiveException("ARCHIVE_TOO_LARGE", "ZIP exceeds ${limits.maxArchiveBytes} bytes")
        }
        val output = ByteArrayOutputStream()
        var fileCount = 0
        var extractedBytes = 0L
        var redactedValues = 0
        val malformed = mutableListOf<String>()
        try {
            ZipInputStream(ByteArrayInputStream(source)).use { input ->
                ZipOutputStream(output).use { zip ->
                    var entry = input.nextEntry
                    while (entry != null) {
                        val name = entry.name.replace('\\', '/')
                        validateName(name)
                        if (name.split('/').size > limits.maxDepth) {
                            throw InvalidArchiveException("ARCHIVE_TOO_DEEP", "ZIP entry depth exceeds ${limits.maxDepth}")
                        }
                        val target = ZipEntry(name).apply { time = entry.time }
                        zip.putNextEntry(target)
                        if (!entry.isDirectory) {
                            fileCount++
                            if (fileCount > limits.maxFiles) {
                                throw InvalidArchiveException("TOO_MANY_FILES", "ZIP contains more than ${limits.maxFiles} files")
                            }
                            val bytes = readEntry(input) { read ->
                                extractedBytes += read
                                if (extractedBytes > limits.maxExtractedBytes) {
                                    throw InvalidArchiveException(
                                        "ZIP_BOMB_DETECTED",
                                        "Extracted content exceeds ${limits.maxExtractedBytes} bytes",
                                    )
                                }
                                if (extractedBytes / source.size.coerceAtLeast(1) > limits.maxCompressionRatio) {
                                    throw InvalidArchiveException(
                                        "ZIP_BOMB_DETECTED",
                                        "ZIP compression ratio exceeds ${limits.maxCompressionRatio}",
                                    )
                                }
                            }
                            if (isYaml(name)) {
                                val redacted = yamlRedactor.redact(bytes)
                                redactedValues += redacted.redactedValues
                                if (!redacted.safelyParsed) malformed += name
                                zip.write(redacted.content)
                            } else {
                                zip.write(bytes)
                            }
                        }
                        zip.closeEntry()
                        input.closeEntry()
                        entry = input.nextEntry
                    }
                }
            }
        } catch (error: ZipException) {
            throw InvalidArchiveException("INVALID_ZIP", error.message ?: "Invalid ZIP archive")
        }
        if (fileCount == 0) throw InvalidArchiveException("EMPTY_ARCHIVE", "ZIP does not contain files")
        return RedactedArchive(output.toByteArray(), redactedValues, malformed)
    }

    private fun readEntry(input: ZipInputStream, onRead: (Int) -> Unit): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            onRead(read)
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun validateName(name: String) {
        if (name.isBlank() || name.startsWith('/') || DRIVE_PREFIX.containsMatchIn(name)) {
            throw InvalidArchiveException("INVALID_ARCHIVE_PATH", "ZIP contains an absolute or empty path")
        }
        if (name.split('/').any { it == ".." }) {
            throw InvalidArchiveException("ZIP_PATH_TRAVERSAL", "ZIP contains a parent path segment")
        }
        if ('\u0000' in name) throw InvalidArchiveException("INVALID_ARCHIVE_PATH", "ZIP path contains a null byte")
    }

    private fun isYaml(name: String) = name.endsWith(".yaml", true) || name.endsWith(".yml", true)

    private companion object {
        val DRIVE_PREFIX = Regex("^[A-Za-z]:")
    }
}
