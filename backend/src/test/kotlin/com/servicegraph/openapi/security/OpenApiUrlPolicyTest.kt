package com.servicegraph.openapi.security

import com.servicegraph.openapi.exception.OpenApiUrlRejectedException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class OpenApiUrlPolicyTest {
    private val policy = OpenApiUrlPolicy()

    @Test
    fun `wildcard host accepts subdomain but not parent domain`() {
        policy.buildUrl(
            "https://{serviceId}.dev.company.local/{serviceId}/v3/api-docs",
            "order-service",
            listOf("*.dev.company.local"),
        )
        assertThrows<OpenApiUrlRejectedException> {
            policy.buildUrl(
                "https://dev.company.local/{serviceId}/v3/api-docs",
                "order-service",
                listOf("*.dev.company.local"),
            )
        }
    }

    @Test
    fun `loopback and cloud metadata addresses are rejected before request`() {
        val loopback = policy.buildUrl("http://127.0.0.1/{serviceId}", "orders", listOf("127.0.0.1"))
        assertThrows<OpenApiUrlRejectedException> { policy.validateRemoteAddress(loopback, listOf("127.0.0.1")) }

        val metadata = policy.buildUrl("http://169.254.169.254/{serviceId}", "orders", listOf("169.254.169.254"))
        assertThrows<OpenApiUrlRejectedException> {
            policy.validateRemoteAddress(metadata, listOf("169.254.169.254"))
        }
    }

    @Test
    fun `unsupported schemes credentials and malformed service IDs are rejected`() {
        assertThrows<OpenApiUrlRejectedException> {
            policy.buildUrl("file://host1/{serviceId}", "orders", listOf("host1"))
        }
        assertThrows<OpenApiUrlRejectedException> {
            policy.buildUrl("https://user:secret@host1/{serviceId}", "orders", listOf("host1"))
        }
        assertThrows<OpenApiUrlRejectedException> {
            policy.buildUrl("https://host1/{serviceId}", "../metadata", listOf("host1"))
        }
    }
}
