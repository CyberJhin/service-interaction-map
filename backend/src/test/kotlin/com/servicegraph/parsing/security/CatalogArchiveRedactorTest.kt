package com.servicegraph.parsing.security

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class CatalogArchiveRedactorTest {
    private val redactor = CatalogArchiveRedactor(YamlSecretRedactor())

    @Test
    fun `persistable archive contains only redacted yaml`() {
        val archive = zip(
            mapOf(
                "service/config.yaml" to "spring:\n  password: super-secret\n  application:\n    name: service\n",
                "README.md" to "documentation",
            ),
        )

        val result = redactor.redact(archive)
        val entries = unzip(result.content)

        assertThat(result.redactedValues).isEqualTo(1)
        assertThat(entries.getValue("service/config.yaml"))
            .contains(YamlSecretRedactor.REDACTED_VALUE)
            .doesNotContain("super-secret")
        assertThat(entries.getValue("README.md")).isEqualTo("documentation")
    }

    private fun zip(entries: Map<String, String>): ByteArray = ByteArrayOutputStream().also { bytes ->
        ZipOutputStream(bytes).use { output ->
            entries.forEach { (name, content) ->
                output.putNextEntry(ZipEntry(name))
                output.write(content.toByteArray())
                output.closeEntry()
            }
        }
    }.toByteArray()

    private fun unzip(source: ByteArray): Map<String, String> = buildMap {
        ZipInputStream(ByteArrayInputStream(source)).use { input ->
            var entry = input.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) put(entry.name, input.readBytes().toString(Charsets.UTF_8))
                input.closeEntry()
                entry = input.nextEntry
            }
        }
    }
}
