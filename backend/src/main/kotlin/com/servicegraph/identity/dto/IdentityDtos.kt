package com.servicegraph.identity.dto

import com.servicegraph.identity.model.LocalUser
import com.servicegraph.identity.model.UserRole
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import java.time.Instant

data class InitialSetupRequest(
    @field:NotBlank @field:Size(min = 3, max = 64) val username: String,
    @field:NotBlank @field:Size(max = 120) val displayName: String,
    @field:NotBlank @field:Size(min = 12, max = 128) val password: String,
)

data class LoginRequest(
    @field:NotBlank val username: String,
    @field:NotBlank val password: String,
)

data class CreateLocalUserRequest(
    @field:NotBlank @field:Size(min = 3, max = 64) val username: String,
    @field:NotBlank @field:Size(max = 120) val displayName: String,
    @field:NotBlank @field:Size(min = 12, max = 128) val password: String,
    val role: UserRole = UserRole.USER,
)

data class UpdateLocalUserRequest(
    @field:NotBlank @field:Size(min = 3, max = 64) val username: String,
    @field:NotBlank @field:Size(max = 120) val displayName: String,
    val role: UserRole,
    val enabled: Boolean,
    @field:Size(min = 12, max = 128) val password: String? = null,
)

data class LocalUserResponse(
    val id: String,
    val username: String,
    val displayName: String,
    val role: UserRole,
    val enabled: Boolean,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class AuthSessionResponse(
    val authenticated: Boolean,
    val setupRequired: Boolean,
    val user: LocalUserResponse?,
)

fun LocalUser.toResponse() = LocalUserResponse(
    id = id,
    username = username,
    displayName = displayName,
    role = role,
    enabled = enabled,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
