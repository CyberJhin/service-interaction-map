package com.servicegraph.parsing.archive

data class ArchiveLimits(
    val maxArchiveBytes: Long = 200L * 1024 * 1024,
    val maxFiles: Int = 10_000,
    val maxDepth: Int = 20,
    val maxExtractedBytes: Long = 1024L * 1024 * 1024,
    val maxCompressionRatio: Long = 100,
)
