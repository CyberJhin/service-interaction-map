package com.servicegraph.openapi.service

import com.servicegraph.openapi.client.OpenApiDocumentFetcher
import com.servicegraph.openapi.dto.OpenApiProbeResponse
import com.servicegraph.openapi.dto.OpenApiProbeResultResponse
import com.servicegraph.openapi.dto.PreviewOpenApiProfileRequest
import com.servicegraph.openapi.parser.OpenApiDocumentInspector
import org.springframework.stereotype.Service
import java.net.URI

@Service
class OpenApiProbeService(
    private val profiles: OpenApiProfileService,
    private val http: OpenApiDocumentFetcher,
    private val inspector: OpenApiDocumentInspector,
) {
    fun probe(request: PreviewOpenApiProfileRequest): OpenApiProbeResponse {
        val profile = profiles.effectiveProfile(request.profile)
        val preview = profiles.preview(request)
        val results = preview.urls.map { item -> probeOne(item.sourceId, item.sourceName, item.url, profile) }
        return OpenApiProbeResponse(request.serviceId, results)
    }

    private fun probeOne(
        sourceId: String,
        sourceName: String,
        url: String,
        profile: com.servicegraph.openapi.model.OpenApiProfile,
    ): OpenApiProbeResultResponse {
        val started = System.nanoTime()
        return try {
            val response = http.fetch(URI.create(url), profile)
            when {
                response.statusCode in 200..299 -> {
                    val inspection = inspector.inspect(response.body)
                    OpenApiProbeResultResponse(
                        sourceId,
                        sourceName,
                        url,
                        "SUCCESS",
                        response.statusCode,
                        inspection.specificationVersion,
                        inspection.operationCount,
                        inspection.schemaCount,
                        response.durationMs,
                    )
                }
                response.statusCode == 401 || response.statusCode == 403 -> result(
                    sourceId, sourceName, url, "AUTH_ERROR", response.statusCode, started, "Authorization failed",
                )
                else -> result(
                    sourceId, sourceName, url, "HTTP_ERROR", response.statusCode, started,
                    "HTTP ${response.statusCode}",
                )
            }
        } catch (error: Exception) {
            val status = when (error) {
                is com.servicegraph.openapi.exception.OpenApiUrlRejectedException -> "REJECTED"
                is java.net.http.HttpTimeoutException -> "TIMEOUT"
                is java.net.ConnectException, is java.net.UnknownHostException -> "UNAVAILABLE"
                is IllegalArgumentException -> "INVALID_DOCUMENT"
                else -> "UNAVAILABLE"
            }
            result(sourceId, sourceName, url, status, null, started, error.message ?: error.javaClass.simpleName)
        }
    }

    private fun result(
        sourceId: String,
        sourceName: String,
        url: String,
        status: String,
        httpStatus: Int?,
        started: Long,
        error: String,
    ) = OpenApiProbeResultResponse(
        sourceId = sourceId,
        sourceName = sourceName,
        url = url,
        status = status,
        httpStatus = httpStatus,
        durationMs = (System.nanoTime() - started) / 1_000_000,
        error = error,
    )
}
