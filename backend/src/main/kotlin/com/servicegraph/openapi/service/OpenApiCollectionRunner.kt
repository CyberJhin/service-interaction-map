package com.servicegraph.openapi.service

import com.servicegraph.openapi.client.OpenApiDocumentFetcher
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiDocument
import com.servicegraph.openapi.model.OpenApiFetchAttempt
import com.servicegraph.openapi.model.OpenApiProfile
import com.servicegraph.openapi.model.OpenApiServiceResult
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.model.OpenApiSource
import com.servicegraph.openapi.parser.OpenApiContractParser
import com.servicegraph.openapi.repository.OpenApiCollectionRepository
import com.servicegraph.openapi.storage.OpenApiDocumentStorage
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Component
class OpenApiCollectionRunner(
    private val repository: OpenApiCollectionRepository,
    private val fetcher: OpenApiDocumentFetcher,
    private val parser: OpenApiContractParser,
    private val storage: OpenApiDocumentStorage,
    private val relationMatcher: OpenApiRelationMatcher? = null,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun run(collectionId: String) {
        val collection = repository.find(collectionId) ?: return
        repository.updateStatus(collectionId, OpenApiCollectionStatus.RUNNING, startedAt = Instant.now())
        val executor = Executors.newFixedThreadPool(collection.settingsSnapshot.maxParallelRequests)
        try {
            val futures = repository.serviceResults(collectionId).map { queued ->
                executor.submit { process(queued, collection.settingsSnapshot) }
            }
            futures.forEach { future -> runCatching { future.get() }.onFailure { log.error("OpenAPI worker failed", it) } }
            runCatching { relationMatcher?.match(collectionId) }
                .onFailure { log.error("OpenAPI relation matching failed for collection {}", collectionId, it) }
            val counts = repository.refreshCounts(collectionId).counts
            val cancelled = repository.cancellationRequested(collectionId)
            val status = when {
                cancelled -> OpenApiCollectionStatus.CANCELLED
                counts.processed < counts.total -> OpenApiCollectionStatus.FAILED
                counts.success == counts.total -> OpenApiCollectionStatus.COMPLETED
                else -> OpenApiCollectionStatus.COMPLETED_WITH_ERRORS
            }
            repository.updateStatus(collectionId, status, finishedAt = Instant.now())
        } catch (error: Exception) {
            log.error("OpenAPI collection {} failed", collectionId, error)
            repository.updateStatus(
                collectionId,
                OpenApiCollectionStatus.FAILED,
                finishedAt = Instant.now(),
                failureDetail = error.message,
            )
        } finally {
            executor.shutdownNow()
            executor.awaitTermination(5, TimeUnit.SECONDS)
            repository.refreshCounts(collectionId)
        }
    }

    private fun process(queued: OpenApiServiceResult, profile: OpenApiProfile) {
        if (repository.cancellationRequested(queued.collectionId)) {
            save(queued.copy(status = OpenApiServiceResultStatus.CANCELLED, finishedAt = Instant.now()))
            return
        }
        val startedAt = Instant.now()
        var current = queued.copy(status = OpenApiServiceResultStatus.RUNNING, startedAt = startedAt)
        repository.saveServiceResult(current)
        val attempts = mutableListOf<OpenApiFetchAttempt>()
        try {
            val sources = orderedSources(profile, current.serviceId)
            sourceLoop@ for (source in sources) {
                val uri = URI.create(source.urlTemplate.replace("{serviceId}", current.serviceId))
                for (tryNumber in 0..profile.maxRetries) {
                    if (repository.cancellationRequested(current.collectionId)) {
                        save(current.copy(status = OpenApiServiceResultStatus.CANCELLED, attempts = attempts, finishedAt = Instant.now()))
                        return
                    }
                    val attemptStarted = System.nanoTime()
                    try {
                        val response = fetcher.fetch(uri, profile)
                        if (response.statusCode !in 200..299) {
                            attempts += attempt(
                                source,
                                uri,
                                "HTTP_ERROR",
                                response.durationMs,
                                response.statusCode,
                                "HTTP_${response.statusCode}",
                                "HTTP ${response.statusCode}",
                            )
                            if (response.statusCode >= 500 && tryNumber < profile.maxRetries) continue
                            continue@sourceLoop
                        }
                        val hash = sha256(response.body)
                        val contract = parser.parse(hash, response.body)
                        val stored = storage.store(response.body)
                        repository.saveDocument(
                            OpenApiDocument(
                                hash = hash,
                                storageKey = stored.storageKey,
                                specificationVersion = contract.inspection.specificationVersion,
                                originalContentType = response.contentType,
                                compressedSizeBytes = stored.compressedSizeBytes,
                                uncompressedSizeBytes = stored.uncompressedSizeBytes,
                                createdAt = Instant.now(),
                            ),
                        )
                        if (!repository.hasParsedContract(hash)) {
                            repository.saveContract(hash, contract.operations, contract.schemas)
                        }
                        attempts += attempt(source, uri, "SUCCESS", response.durationMs, response.statusCode)
                        val finished = Instant.now()
                        current = current.copy(
                            status = OpenApiServiceResultStatus.SUCCESS,
                            attempts = attempts,
                            usedSourceId = source.id,
                            usedSourceKind = source.kind,
                            documentHash = hash,
                            operationCount = contract.operations.size,
                            schemaCount = contract.schemas.size,
                            finishedAt = finished,
                            documentReceivedAt = finished,
                        )
                        repository.rememberSuccessfulSource(profile.id, current.serviceId, source.id, finished)
                        save(current)
                        return
                    } catch (error: Exception) {
                        val cause = rootCause(error)
                        val invalid = cause is IllegalArgumentException &&
                            cause !is com.servicegraph.openapi.exception.OpenApiUrlRejectedException
                        attempts += attempt(
                            source,
                            uri,
                            if (invalid) "INVALID_DOCUMENT" else "UNAVAILABLE",
                            (System.nanoTime() - attemptStarted) / 1_000_000,
                            errorCode = cause.javaClass.simpleName,
                            errorDetail = cause.message,
                        )
                        if (!invalid && tryNumber < profile.maxRetries) continue
                        continue@sourceLoop
                    }
                }
            }
            val status = finalStatus(attempts)
            val last = attempts.lastOrNull()
            save(
                current.copy(
                    status = status,
                    attempts = attempts,
                    errorCode = last?.errorCode ?: "OPENAPI_NOT_AVAILABLE",
                    errorDetail = last?.errorDetail ?: "No enabled OpenAPI source succeeded",
                    finishedAt = Instant.now(),
                ),
            )
        } catch (error: Exception) {
            save(
                current.copy(
                    status = OpenApiServiceResultStatus.FAILED,
                    attempts = attempts,
                    errorCode = rootCause(error).javaClass.simpleName,
                    errorDetail = rootCause(error).message,
                    finishedAt = Instant.now(),
                ),
            )
        }
    }

    private fun orderedSources(profile: OpenApiProfile, serviceId: String): List<OpenApiSource> {
        val group = if (serviceId.startsWith(profile.prefixMatch, ignoreCase = true)) {
            com.servicegraph.openapi.model.OpenApiRoutingGroup.PREFIX
        } else {
            com.servicegraph.openapi.model.OpenApiRoutingGroup.DEFAULT
        }
        val byId = profile.sources.filter { it.enabled }.associateBy { it.id }
        val regular = profile.routing.filter { it.group == group }.sortedBy { it.priority }.mapNotNull { byId[it.sourceId] }
        val remembered = repository.lastSuccessfulSource(profile.id, serviceId)?.let(byId::get)
        return listOfNotNull(remembered).plus(regular).distinctBy { it.id }
    }

    private fun finalStatus(attempts: List<OpenApiFetchAttempt>): OpenApiServiceResultStatus = when {
        attempts.any { it.status == "INVALID_DOCUMENT" } -> OpenApiServiceResultStatus.INVALID_DOCUMENT
        attempts.any { it.httpStatus == 401 || it.httpStatus == 403 } -> OpenApiServiceResultStatus.AUTH_ERROR
        attempts.isNotEmpty() && attempts.all { it.httpStatus == 404 } -> OpenApiServiceResultStatus.NOT_FOUND
        else -> OpenApiServiceResultStatus.UNAVAILABLE
    }

    private fun attempt(
        source: OpenApiSource,
        uri: URI,
        status: String,
        durationMs: Long,
        httpStatus: Int? = null,
        errorCode: String? = null,
        errorDetail: String? = null,
    ) = OpenApiFetchAttempt(source.id, source.kind, uri.toString(), status, httpStatus, durationMs, errorCode, errorDetail)

    private fun save(result: OpenApiServiceResult) {
        repository.saveServiceResult(result)
        repository.refreshCounts(result.collectionId)
    }

    private fun rootCause(error: Throwable): Throwable {
        var current = error
        while (current.cause != null && current.cause !== current) current = current.cause!!
        return current
    }

    private fun sha256(content: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(content)
        .joinToString("") { "%02x".format(it) }
}
