package com.servicegraph.openapi.security

import com.servicegraph.openapi.exception.OpenApiUrlRejectedException
import org.springframework.stereotype.Component
import java.net.InetAddress
import java.net.URI

@Component
class OpenApiUrlPolicy {
    private val serviceIdPattern = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")
    private val hostPattern = Regex("^(\\*\\.)?[A-Za-z0-9](?:[A-Za-z0-9.-]{0,253}[A-Za-z0-9])?$")

    fun validateAllowedHosts(patterns: List<String>): List<String> = patterns.map { value ->
        val normalized = value.trim().lowercase().removeSuffix(".")
        if (!hostPattern.matches(normalized) || normalized.contains("..")) {
            throw OpenApiUrlRejectedException("Invalid allowed host pattern '$value'")
        }
        normalized
    }.distinct()

    fun buildUrl(template: String, serviceId: String, allowedHosts: List<String>): URI {
        if (!serviceIdPattern.matches(serviceId)) {
            throw OpenApiUrlRejectedException("Invalid serviceId '$serviceId'")
        }
        if (!template.contains("{serviceId}")) {
            throw OpenApiUrlRejectedException("URL template must contain {serviceId}")
        }
        val uri = runCatching { URI.create(template.replace("{serviceId}", serviceId)) }
            .getOrElse { throw OpenApiUrlRejectedException("URL template is invalid: ${it.message}") }
        validateUri(uri, allowedHosts)
        return uri
    }

    fun validateRemoteAddress(uri: URI, allowedHosts: List<String>): List<InetAddress> {
        validateUri(uri, allowedHosts)
        val addresses = runCatching { InetAddress.getAllByName(uri.host).toList() }
            .getOrElse { throw OpenApiUrlRejectedException("Host '${uri.host}' cannot be resolved") }
        if (addresses.isEmpty()) throw OpenApiUrlRejectedException("Host '${uri.host}' has no addresses")
        addresses.forEach { address ->
            if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isMulticastAddress) {
                throw OpenApiUrlRejectedException("Address '${address.hostAddress}' is not allowed")
            }
            if (address.hostAddress.substringBefore('%') in metadataAddresses) {
                throw OpenApiUrlRejectedException("Cloud metadata address is not allowed")
            }
        }
        return addresses
    }

    private fun validateUri(uri: URI, allowedHosts: List<String>) {
        if (uri.scheme?.lowercase() !in setOf("http", "https")) {
            throw OpenApiUrlRejectedException("Only http and https OpenAPI sources are allowed")
        }
        if (uri.host.isNullOrBlank()) throw OpenApiUrlRejectedException("URL must contain a host")
        if (uri.userInfo != null) throw OpenApiUrlRejectedException("Credentials in OpenAPI URL are not allowed")
        if (uri.fragment != null) throw OpenApiUrlRejectedException("URL fragments are not allowed")
        if (!isAllowedHost(uri.host, allowedHosts)) {
            throw OpenApiUrlRejectedException("Host '${uri.host}' is outside the allowlist")
        }
    }

    private fun isAllowedHost(host: String, patterns: List<String>): Boolean {
        val normalized = host.lowercase().removeSuffix(".")
        return patterns.any { pattern ->
            val rule = pattern.lowercase().removeSuffix(".")
            if (rule.startsWith("*.")) {
                val suffix = rule.removePrefix("*.")
                normalized.endsWith(".$suffix") && normalized != suffix
            } else {
                normalized == rule
            }
        }
    }

    private companion object {
        val metadataAddresses = setOf("169.254.169.254", "100.100.100.200")
    }
}
