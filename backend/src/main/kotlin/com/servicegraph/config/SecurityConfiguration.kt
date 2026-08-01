package com.servicegraph.config

import com.fasterxml.jackson.databind.ObjectMapper
import com.servicegraph.identity.security.LocalUserStateFilter
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.context.HttpSessionSecurityContextRepository
import org.springframework.security.web.context.SecurityContextHolderFilter
import org.springframework.security.web.context.SecurityContextRepository
import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler

@Configuration
@EnableMethodSecurity
@ConditionalOnProperty(name = ["service-map.security.enabled"], havingValue = "true")
class EnabledSecurityConfiguration(
    private val objectMapper: ObjectMapper,
) {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder(12)

    @Bean
    fun authenticationManager(configuration: AuthenticationConfiguration): AuthenticationManager =
        configuration.authenticationManager

    @Bean
    fun securityContextRepository(): SecurityContextRepository = HttpSessionSecurityContextRepository()

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        securityContextRepository: SecurityContextRepository,
        localUserStateFilter: LocalUserStateFilter,
    ): SecurityFilterChain {
        val csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse().also {
            it.setCookiePath("/")
        }
        val csrfHandler = CsrfTokenRequestAttributeHandler()
        return http
            .cors(Customizer.withDefaults())
            .csrf {
                it.csrfTokenRepository(csrfRepository)
                    .csrfTokenRequestHandler(csrfHandler)
            }
            .securityContext { it.securityContextRepository(securityContextRepository) }
            .addFilterAfter(localUserStateFilter, SecurityContextHolderFilter::class.java)
            .requestCache { it.disable() }
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .logout { it.disable() }
            .authorizeHttpRequests {
                it.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/auth/session").permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/auth/setup", "/api/v1/auth/login").permitAll()
                    .anyRequest().authenticated()
            }
            .exceptionHandling {
                it.authenticationEntryPoint { request, response, _ ->
                    writeProblem(response, request, 401, "AUTHENTICATION_REQUIRED", "Authentication is required")
                }
                it.accessDeniedHandler { request, response, _ ->
                    writeProblem(response, request, 403, "ACCESS_DENIED", "Access is denied")
                }
            }
            .build()
    }

    private fun writeProblem(
        response: HttpServletResponse,
        request: HttpServletRequest,
        status: Int,
        code: String,
        detail: String,
    ) {
        response.status = status
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        objectMapper.writeValue(
            response.outputStream,
            mapOf(
                "type" to "https://service-map/errors/${code.lowercase().replace('_', '-')}",
                "title" to if (status == 401) "Unauthorized" else "Forbidden",
                "status" to status,
                "detail" to detail,
                "instance" to request.requestURI,
                "code" to code,
            ),
        )
    }
}

@Configuration
@ConditionalOnProperty(
    name = ["service-map.security.enabled"],
    havingValue = "false",
    matchIfMissing = true,
)
class DisabledSecurityConfiguration {
    @Bean
    fun permissiveSecurityFilterChain(http: HttpSecurity): SecurityFilterChain = http
        .csrf { it.disable() }
        .cors(Customizer.withDefaults())
        .authorizeHttpRequests { it.anyRequest().permitAll() }
        .build()
}
