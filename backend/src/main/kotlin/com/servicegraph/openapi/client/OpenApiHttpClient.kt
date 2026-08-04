package com.servicegraph.openapi.client

import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.security.OpenApiUrlPolicy
import org.springframework.stereotype.Component
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

data class OpenApiHttpResponse(
    val finalUri: URI,
    val statusCode: Int,
    val contentType: String?,
    val body: ByteArray,
    val durationMs: Long,
)

fun interface OpenApiDocumentFetcher {
    fun fetch(uri: URI, profile: OpenApiProfile): OpenApiHttpResponse
}

@Component
class OpenApiHttpClient(
    private val urlPolicy: OpenApiUrlPolicy,
) : OpenApiDocumentFetcher {
    override fun fetch(uri: URI, profile: OpenApiProfile): OpenApiHttpResponse {
        val client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(profile.connectTimeoutMs.toLong()))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()
        var current = uri
        val started = System.nanoTime()
        repeat(MAX_REDIRECTS + 1) { redirectIndex ->
            urlPolicy.validateRemoteAddress(current, profile.allowedHosts)
            val request = HttpRequest.newBuilder(current)
                .timeout(Duration.ofMillis(profile.readTimeoutMs.toLong()))
                .header("Accept", OPENAPI_ACCEPT)
                .header("User-Agent", "service-interaction-map-openapi/1.0")
                .GET()
                .build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofInputStream())
            response.body().use { stream ->
                if (response.statusCode() in REDIRECT_CODES) {
                    if (redirectIndex >= MAX_REDIRECTS) throw IllegalArgumentException("Too many OpenAPI redirects")
                    val location = response.headers().firstValue("location").orElseThrow {
                        IllegalArgumentException("OpenAPI redirect has no Location header")
                    }
                    current = current.resolve(location)
                    urlPolicy.validateRemoteAddress(current, profile.allowedHosts)
                } else {
                    val contentType = response.headers().firstValue("content-type").orElse(null)
                    if (response.statusCode() in 200..299) validateContentType(contentType)
                    val body = readLimited(stream, profile.maxDocumentBytes)
                    return OpenApiHttpResponse(
                        finalUri = current,
                        statusCode = response.statusCode(),
                        contentType = contentType,
                        body = body,
                        durationMs = (System.nanoTime() - started) / 1_000_000,
                    )
                }
            }
        }
        error("Redirect loop was not terminated")
    }

    private fun validateContentType(value: String?) {
        if (value.isNullOrBlank()) return
        val mediaType = value.substringBefore(';').trim().lowercase()
        if (mediaType !in allowedContentTypes && !mediaType.endsWith("+json") && !mediaType.endsWith("+yaml")) {
            throw IllegalArgumentException("Unsupported OpenAPI Content-Type '$mediaType'")
        }
    }

    private fun readLimited(stream: java.io.InputStream, maxBytes: Long): ByteArray {
        val output = java.io.ByteArrayOutputStream(minOf(maxBytes, 64 * 1024).toInt())
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw IllegalArgumentException("OpenAPI document exceeds $maxBytes bytes")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private companion object {
        const val MAX_REDIRECTS = 3
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        const val OPENAPI_ACCEPT =
            "application/json, application/yaml, application/vnd.oai.openapi+json, application/vnd.oai.openapi+yaml, text/yaml, text/plain"
        val allowedContentTypes = setOf(
            "application/json",
            "application/yaml",
            "application/x-yaml",
            "application/vnd.oai.openapi",
            "application/vnd.oai.openapi+json",
            "application/vnd.oai.openapi+yaml",
            "text/yaml",
            "text/x-yaml",
            "text/plain",
        )
    }
}
