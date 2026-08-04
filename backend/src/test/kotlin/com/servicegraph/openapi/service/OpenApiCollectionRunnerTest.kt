package com.servicegraph.openapi.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.openapi.client.OpenApiDocumentFetcher
import com.servicegraph.openapi.client.OpenApiHttpResponse
import com.servicegraph.openapi.model.OpenApiCollection
import com.servicegraph.openapi.model.OpenApiCollectionCounts
import com.servicegraph.openapi.model.OpenApiCollectionStatus
import com.servicegraph.openapi.model.OpenApiCollectionTrigger
import com.servicegraph.openapi.model.OpenApiServiceResultStatus
import com.servicegraph.openapi.parser.OpenApiContractParser
import com.servicegraph.openapi.parser.OpenApiDocumentInspector
import com.servicegraph.openapi.repository.InMemoryOpenApiCollectionRepository
import com.servicegraph.openapi.repository.InMemoryOpenApiProfileRepository
import com.servicegraph.openapi.storage.OpenApiDocumentStorage
import org.junit.jupiter.api.Test
import java.net.URI
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class OpenApiCollectionRunnerTest {
    private val mapper = ObjectMapper().findAndRegisterModules()
    private val profile = requireNotNull(InMemoryOpenApiProfileRepository().find())

    @Test
    fun `default fallback remembers successful source for the next snapshot`() {
        val repository = InMemoryOpenApiCollectionRepository()
        val calls = mutableListOf<String>()
        var secondSnapshot = false
        val fetcher = OpenApiDocumentFetcher { uri, _ ->
            calls += uri.host
            if (!secondSnapshot && uri.host == "host1") response(uri, 404, ByteArray(0)) else response(uri, 200, openApi())
        }
        val runner = runner(repository, fetcher)
        val first = collection("collection-1", listOf("billing-service"), repository)
        runner.run(first.id)

        val result = repository.serviceResults(first.id).single()
        check(result.status == OpenApiServiceResultStatus.SUCCESS)
        check(result.usedSourceId == "individual-host")
        check(result.attempts.map { it.sourceId } == listOf("common-gateway", "individual-host"))

        calls.clear()
        secondSnapshot = true
        val second = collection("collection-2", listOf("billing-service"), repository)
        runner.run(second.id)
        check(repository.serviceResults(second.id).single().attempts.first().sourceId == "individual-host")
        check(calls.first() == "billing-service.dev.company.local")
    }

    @Test
    fun `prefix routing and invalid 200 response fall back without stopping collection`() {
        val repository = InMemoryOpenApiCollectionRepository()
        val fetcher = OpenApiDocumentFetcher { uri, _ ->
            when {
                uri.host.equals("ch-orders.dev.company.local", ignoreCase = true) -> response(uri, 200, openApi())
                uri.host == "host1" -> response(uri, 200, """{"status":"ok"}""".toByteArray())
                else -> response(uri, 200, openApi())
            }
        }
        val snapshot = collection("collection-prefix", listOf("CH-orders", "billing-service"), repository)
        runner(repository, fetcher).run(snapshot.id)

        val byService = repository.serviceResults(snapshot.id).associateBy { it.serviceId }
        check(byService.getValue("CH-orders").attempts.single().sourceId == "individual-host")
        val billingAttempts = byService.getValue("billing-service").attempts.map { it.status }
        check(billingAttempts == listOf("INVALID_DOCUMENT", "SUCCESS")) { "Unexpected attempts: $billingAttempts" }
        check(repository.find(snapshot.id)?.status == OpenApiCollectionStatus.COMPLETED)
    }

    @Test
    fun `one hundred services respect parallelism and reuse one physical document`() {
        val repository = InMemoryOpenApiCollectionRepository()
        val active = AtomicInteger()
        val maximum = AtomicInteger()
        val fetcher = OpenApiDocumentFetcher { uri, _ ->
            val current = active.incrementAndGet()
            maximum.updateAndGet { maxOf(it, current) }
            try {
                Thread.sleep(3)
                response(uri, 200, openApi())
            } finally {
                active.decrementAndGet()
            }
        }
        val root = Files.createTempDirectory("openapi-runner-stress-")
        val runner = runner(repository, fetcher, root)
        val services = (1..100).map { "service-${it.toString().padStart(3, '0')}" }
        val snapshot = collection("collection-stress", services, repository)
        runner.run(snapshot.id)

        val finished = requireNotNull(repository.find(snapshot.id))
        check(finished.status == OpenApiCollectionStatus.COMPLETED)
        check(finished.counts.success == 100)
        check(maximum.get() in 2..profile.maxParallelRequests)
        val documents = Files.walk(root).use { paths -> paths.filter(Files::isRegularFile).count() }
        check(documents == 1L)
        check(repository.serviceResults(snapshot.id).mapNotNull { it.documentHash }.distinct().size == 1)
    }

    @Test
    fun `timeouts and missing documents are isolated per service`() {
        val repository = InMemoryOpenApiCollectionRepository()
        val calls = ConcurrentHashMap<String, AtomicInteger>()
        val fetcher = OpenApiDocumentFetcher { uri, _ ->
            calls.computeIfAbsent(uri.host) { AtomicInteger() }.incrementAndGet()
            when {
                uri.path.contains("timeout-service") -> throw java.net.http.HttpTimeoutException("timed out")
                uri.path.contains("missing-service") -> response(uri, 404, ByteArray(0))
                else -> response(uri, 200, openApi())
            }
        }
        val snapshot = collection("collection-errors", listOf("ok-service", "timeout-service", "missing-service"), repository)
        runner(repository, fetcher).run(snapshot.id)
        val results = repository.serviceResults(snapshot.id).associateBy { it.serviceId }
        check(results.getValue("ok-service").status == OpenApiServiceResultStatus.SUCCESS)
        check(results.getValue("timeout-service").status == OpenApiServiceResultStatus.UNAVAILABLE)
        check(results.getValue("missing-service").status == OpenApiServiceResultStatus.NOT_FOUND)
        check(repository.find(snapshot.id)?.status == OpenApiCollectionStatus.COMPLETED_WITH_ERRORS)
    }

    @Test
    fun `prefix service falls back from unavailable individual host to common gateway`() {
        val repository = InMemoryOpenApiCollectionRepository()
        val fetcher = OpenApiDocumentFetcher { uri, _ ->
            if (uri.host.equals("ch-orders.dev.company.local", ignoreCase = true)) {
                throw java.net.ConnectException("connection refused")
            }
            response(uri, 200, openApi())
        }
        val snapshot = collection("collection-prefix-fallback", listOf("ch-orders"), repository)
        runner(repository, fetcher).run(snapshot.id)
        val result = repository.serviceResults(snapshot.id).single()
        check(result.status == OpenApiServiceResultStatus.SUCCESS)
        check(result.attempts.map { it.sourceId } == listOf("individual-host", "individual-host", "common-gateway"))
    }

    @Test
    fun `authorization failure uses fallback without marking successful service as auth error`() {
        val repository = InMemoryOpenApiCollectionRepository()
        val fetcher = OpenApiDocumentFetcher { uri, _ ->
            if (uri.host == "host1") response(uri, 401, ByteArray(0)) else response(uri, 200, openApi())
        }
        val snapshot = collection("collection-auth-fallback", listOf("billing-service"), repository)
        runner(repository, fetcher).run(snapshot.id)
        val result = repository.serviceResults(snapshot.id).single()
        check(result.status == OpenApiServiceResultStatus.SUCCESS)
        check(result.attempts.map { it.httpStatus } == listOf(401, 200))
    }

    private fun collection(
        id: String,
        services: List<String>,
        repository: InMemoryOpenApiCollectionRepository,
    ): OpenApiCollection {
        val value = OpenApiCollection(
            id,
            "catalog-test",
            "revision-test",
            repository.nextCollectionNumber("catalog-test", "revision-test"),
            OpenApiCollectionStatus.QUEUED,
            OpenApiCollectionTrigger.MANUAL,
            null,
            "Tester",
            profile,
            OpenApiCollectionCounts(total = services.size),
            Instant.now(),
        )
        repository.create(value, services)
        return value
    }

    private fun runner(
        repository: InMemoryOpenApiCollectionRepository,
        fetcher: OpenApiDocumentFetcher,
        storageRoot: java.nio.file.Path = Files.createTempDirectory("openapi-runner-"),
    ) = OpenApiCollectionRunner(
        repository,
        fetcher,
        OpenApiContractParser(OpenApiDocumentInspector(mapper), mapper),
        OpenApiDocumentStorage(storageRoot.toString()),
    )

    private fun response(uri: URI, status: Int, body: ByteArray) =
        OpenApiHttpResponse(uri, status, "application/json", body, 5)

    private fun openApi() =
        """{"openapi":"3.0.1","paths":{"/orders/{id}":{"get":{"responses":{"200":{"description":"ok","content":{"application/json":{"schema":{"${'$'}ref":"#/components/schemas/OrderDto"}}}}}}}},"components":{"schemas":{"OrderDto":{"type":"object","properties":{"id":{"type":"string","format":"uuid"}}}}}}"""
            .toByteArray()
}
