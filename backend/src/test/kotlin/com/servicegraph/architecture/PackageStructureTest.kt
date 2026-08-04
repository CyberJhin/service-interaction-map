package com.servicegraph.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.io.path.Path
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText

class PackageStructureTest {
    private val sourceRoot = Path("src/main/kotlin/com/servicegraph")
    private val allowedTopLevelPackages = setOf(
        "catalog",
        "config",
        "identity",
        "openapi",
        "parsing",
        "support",
        "web",
    )

    @Test
    fun `source path matches package declaration and uses documented features`() {
        val sources = Files.walk(sourceRoot).use { paths ->
            paths.filter { it.isRegularFile() && it.extension == "kt" }.toList()
        }

        assertFalse(sources.isEmpty(), "Backend Kotlin sources were not found")
        sources.forEach { source ->
            val relative = sourceRoot.relativize(source)
            val packageSegments = relative.parent?.map { it.toString() }.orEmpty()
            val declaredPackage = source.readText()
                .lineSequence()
                .firstOrNull { it.startsWith("package ") }
                ?.removePrefix("package ")

            assertEquals(
                listOf("com", "servicegraph") + packageSegments,
                declaredPackage?.split('.'),
                "Package declaration must match source path for $relative",
            )
            if (packageSegments.isNotEmpty()) {
                assertTrue(
                    packageSegments.first() in allowedTopLevelPackages,
                    "Undocumented top-level package '${packageSegments.first()}' in $relative",
                )
            }
        }
    }

    @Test
    fun `technical concerns do not return as root packages`() {
        val forbidden = setOf(
            "api",
            "application",
            "archive",
            "controller",
            "domain",
            "dto",
            "exception",
            "extractor",
            "graph",
            "infrastructure",
            "mapper",
            "model",
            "parser",
            "repository",
            "resolver",
            "service",
        )
        val present: Set<String> = Files.list(sourceRoot).use { paths ->
            paths.filter { path -> Files.isDirectory(path) }
                .map { path -> path.fileName.toString() }
                .toList()
                .toSet()
        }

        assertTrue(
            present.intersect(forbidden).isEmpty(),
            "Technical root packages found: ${present.intersect(forbidden).sorted()}",
        )
    }
}
