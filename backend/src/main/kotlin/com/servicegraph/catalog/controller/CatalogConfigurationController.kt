package com.servicegraph.catalog.controller

import com.servicegraph.catalog.dto.AliasUpdateRequest
import com.servicegraph.catalog.dto.AliasUpdateResponse
import com.servicegraph.catalog.dto.BindingOverrideRequest
import com.servicegraph.catalog.dto.BindingOverrideResponse
import com.servicegraph.catalog.dto.BindingSettingResponse
import com.servicegraph.catalog.dto.CatalogSettingsResponse
import com.servicegraph.catalog.service.CatalogService
import com.servicegraph.catalog.access.service.CatalogAccessService
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/catalogs/{catalogId}")
class CatalogConfigurationController(
    private val catalogService: CatalogService,
    private val access: CatalogAccessService,
) {
    @PutMapping("/aliases/{logicalName}")
    fun updateAlias(
        @PathVariable catalogId: String,
        @PathVariable logicalName: String,
        @Valid @RequestBody request: AliasUpdateRequest,
    ): AliasUpdateResponse {
        access.requireEditor(catalogId)
        val updated = catalogService.updateAlias(catalogId, logicalName, request.targetServiceId)
        return AliasUpdateResponse(
            logicalName = logicalName,
            targetServiceId = request.targetServiceId,
            relations = updated.graph?.relations?.size ?: 0,
        )
    }

    @DeleteMapping("/aliases/{logicalName}")
    fun deleteAlias(
        @PathVariable catalogId: String,
        @PathVariable logicalName: String,
    ): ResponseEntity<Void> {
        access.requireEditor(catalogId)
        catalogService.deleteAlias(catalogId, logicalName)
        return ResponseEntity.noContent().build()
    }

    @GetMapping("/settings")
    fun settings(@PathVariable catalogId: String): CatalogSettingsResponse {
        access.requireViewer(catalogId)
        val catalog = catalogService.get(catalogId)
        return CatalogSettingsResponse(
            aliases = catalog.aliases,
            aliasSources = catalog.aliases.keys.associateWith { logicalName ->
                catalog.parsingResult?.restIntegrations.orEmpty()
                    .filter { it.integrationKey == logicalName }
                    .map { it.source.relativeFilePath }
                    .distinct()
                    .sorted()
            },
            bindings = catalog.parsingResult?.messageBindings.orEmpty().map { binding ->
                val override = catalog.bindingOverrides[binding.ownerServiceId]?.get(binding.bindingName)
                BindingSettingResponse(
                    serviceId = binding.ownerServiceId,
                    bindingName = binding.bindingName,
                    destination = binding.destination,
                    inferredDirection = binding.direction,
                    inferredBroker = binding.brokerType,
                    overrideDirection = override?.direction,
                    overrideBroker = override?.brokerType,
                )
            }.sortedWith(compareBy({ it.serviceId }, { it.bindingName })),
        )
    }

    @PutMapping("/services/{serviceId}/bindings/{bindingName}/override")
    fun updateBindingOverride(
        @PathVariable catalogId: String,
        @PathVariable serviceId: String,
        @PathVariable bindingName: String,
        @RequestBody request: BindingOverrideRequest,
    ): BindingOverrideResponse {
        access.requireEditor(catalogId)
        val updated = catalogService.updateBindingOverride(
            catalogId,
            serviceId,
            bindingName,
            request.direction,
            request.broker,
        )
        return BindingOverrideResponse(
            serviceId = serviceId,
            bindingName = bindingName,
            direction = request.direction,
            broker = request.broker,
            relations = updated.graph?.relations?.size ?: 0,
        )
    }

    @DeleteMapping("/services/{serviceId}/bindings/{bindingName}/override")
    fun deleteBindingOverride(
        @PathVariable catalogId: String,
        @PathVariable serviceId: String,
        @PathVariable bindingName: String,
    ): ResponseEntity<Void> {
        access.requireEditor(catalogId)
        catalogService.deleteBindingOverride(catalogId, serviceId, bindingName)
        return ResponseEntity.noContent().build()
    }
}
