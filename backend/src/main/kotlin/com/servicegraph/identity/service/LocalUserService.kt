package com.servicegraph.identity.service

import com.servicegraph.identity.dto.CreateLocalUserRequest
import com.servicegraph.identity.dto.InitialSetupRequest
import com.servicegraph.identity.exception.InitialSetupAlreadyCompletedException
import com.servicegraph.identity.exception.LocalUserNotFoundException
import com.servicegraph.identity.model.LocalUser
import com.servicegraph.identity.model.UserRole
import com.servicegraph.identity.repository.LocalUserRepository
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

@Service
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class LocalUserService(
    private val repository: LocalUserRepository,
    private val passwordEncoder: PasswordEncoder,
) {
    fun setupRequired(): Boolean = repository.count() == 0

    @Transactional
    fun initialSetup(request: InitialSetupRequest): LocalUser {
        repository.lockInitialSetup()
        if (repository.count() != 0) throw InitialSetupAlreadyCompletedException()
        val user = createInternal(request.username, request.displayName, request.password, UserRole.ADMIN)
        repository.claimLegacySavedMaps(user)
        repository.claimLegacyCatalogs(user)
        return user
    }

    @Transactional
    fun create(request: CreateLocalUserRequest): LocalUser =
        createInternal(request.username, request.displayName, request.password, request.role)

    fun list(): List<LocalUser> = repository.list()

    fun find(id: String): LocalUser = repository.findById(id) ?: throw LocalUserNotFoundException(id)

    fun findByUsername(username: String): LocalUser = repository.findByUsername(username.trim().lowercase())
        ?: throw LocalUserNotFoundException(username)

    private fun createInternal(
        rawUsername: String,
        rawDisplayName: String,
        password: String,
        role: UserRole,
    ): LocalUser {
        val username = rawUsername.trim().lowercase()
        val displayName = rawDisplayName.trim()
        require(USERNAME.matches(username)) {
            "Username must contain 3-64 lowercase letters, digits, dots, underscores or hyphens"
        }
        require(displayName.isNotEmpty() && displayName.length <= 120) {
            "Display name must contain 1-120 characters"
        }
        validatePassword(password, username)
        val now = Instant.now()
        return repository.create(
            LocalUser(
                id = "user-${UUID.randomUUID()}",
                username = username,
                displayName = displayName,
                passwordHash = passwordEncoder.encode(password),
                role = role,
                enabled = true,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun validatePassword(password: String, username: String) {
        require(password.length in 12..128) { "Password must contain 12-128 characters" }
        require(password.none(Char::isISOControl)) { "Password must not contain control characters" }
        require(!password.contains(username, ignoreCase = true)) { "Password must not contain the username" }
    }

    private companion object {
        val USERNAME = Regex("[a-z0-9][a-z0-9._-]{2,63}")
    }
}
