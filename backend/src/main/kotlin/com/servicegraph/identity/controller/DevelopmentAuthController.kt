package com.servicegraph.identity.controller

import com.servicegraph.identity.dto.AuthSessionResponse
import com.servicegraph.identity.dto.LocalUserResponse
import com.servicegraph.identity.model.UserRole
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnProperty(
    name = ["service-map.security.enabled"],
    havingValue = "false",
    matchIfMissing = true,
)
class DevelopmentAuthController {
    @GetMapping("/session")
    fun session() = AuthSessionResponse(
        authenticated = true,
        setupRequired = false,
        user = LocalUserResponse(
            id = "local-development",
            username = "local",
            displayName = "Локальная область",
            role = UserRole.ADMIN,
            enabled = true,
            createdAt = Instant.EPOCH,
            updatedAt = Instant.EPOCH,
        ),
    )
}
