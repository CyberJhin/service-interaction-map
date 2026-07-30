package com.servicegraph.catalog.dto

import com.servicegraph.parsing.model.BindingDirection
import com.servicegraph.parsing.model.BrokerType
import jakarta.validation.constraints.NotBlank

data class AliasUpdateRequest(
    @field:NotBlank
    val targetServiceId: String,
)

data class AliasUpdateResponse(
    val logicalName: String,
    val targetServiceId: String,
    val relations: Int,
)

data class BindingOverrideRequest(
    val direction: BindingDirection? = null,
    val broker: BrokerType? = null,
)

data class BindingOverrideResponse(
    val serviceId: String,
    val bindingName: String,
    val direction: BindingDirection?,
    val broker: BrokerType?,
    val relations: Int,
)

data class BindingSettingResponse(
    val serviceId: String,
    val bindingName: String,
    val destination: String,
    val inferredDirection: BindingDirection,
    val inferredBroker: BrokerType,
    val overrideDirection: BindingDirection?,
    val overrideBroker: BrokerType?,
)

data class CatalogSettingsResponse(
    val aliases: Map<String, String>,
    val aliasSources: Map<String, List<String>>,
    val bindings: List<BindingSettingResponse>,
)
