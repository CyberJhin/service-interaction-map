package com.servicegraph.parsing.archive

class InvalidArchiveException(
    val code: String,
    message: String,
) : RuntimeException(message)
