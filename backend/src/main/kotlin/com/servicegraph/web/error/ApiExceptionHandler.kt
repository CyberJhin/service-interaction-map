package com.servicegraph.web.error

import com.servicegraph.catalog.exception.CatalogImportException
import com.servicegraph.catalog.exception.CatalogNotFoundException
import com.servicegraph.catalog.exception.CatalogNotReadyException
import com.servicegraph.catalog.exception.UnknownAliasException
import com.servicegraph.catalog.exception.UnknownBindingException
import com.servicegraph.catalog.exception.UnknownServiceException
import com.servicegraph.catalog.exception.DuplicateCatalogRevisionException
import com.servicegraph.catalog.savedmap.exception.SavedMapNotFoundException
import com.servicegraph.catalog.savedmap.exception.SavedMapStateTooLargeException
import com.servicegraph.catalog.savedmap.exception.SavedMapVersionConflictException
import com.servicegraph.parsing.archive.InvalidArchiveException
import com.servicegraph.identity.exception.InitialSetupAlreadyCompletedException
import com.servicegraph.identity.exception.InvalidCredentialsException
import com.servicegraph.identity.exception.LocalUserNotFoundException
import com.servicegraph.identity.exception.UsernameAlreadyExistsException
import com.servicegraph.openapi.exception.OpenApiProfileNotFoundException
import com.servicegraph.openapi.exception.OpenApiProfileVersionConflictException
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.HttpStatus
import org.springframework.http.ProblemDetail
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.server.ResponseStatusException
import java.net.URI

@RestControllerAdvice
class ApiExceptionHandler {
    @ExceptionHandler(CatalogNotFoundException::class)
    fun notFound(error: CatalogNotFoundException, request: HttpServletRequest) =
        problem(HttpStatus.NOT_FOUND, "CATALOG_NOT_FOUND", error.message.orEmpty(), request)

    @ExceptionHandler(SavedMapNotFoundException::class)
    fun savedMapNotFound(error: SavedMapNotFoundException, request: HttpServletRequest) =
        problem(HttpStatus.NOT_FOUND, "SAVED_MAP_NOT_FOUND", error.message.orEmpty(), request)

    @ExceptionHandler(OpenApiProfileNotFoundException::class)
    fun openApiProfileNotFound(error: OpenApiProfileNotFoundException, request: HttpServletRequest) =
        problem(HttpStatus.NOT_FOUND, "OPENAPI_PROFILE_NOT_FOUND", error.message.orEmpty(), request)

    @ExceptionHandler(LocalUserNotFoundException::class)
    fun userNotFound(error: LocalUserNotFoundException, request: HttpServletRequest) =
        problem(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", error.message.orEmpty(), request)

    @ExceptionHandler(InvalidCredentialsException::class)
    fun invalidCredentials(error: InvalidCredentialsException, request: HttpServletRequest) =
        problem(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", error.message.orEmpty(), request)

    @ExceptionHandler(InitialSetupAlreadyCompletedException::class, UsernameAlreadyExistsException::class)
    fun identityConflict(error: RuntimeException, request: HttpServletRequest) =
        problem(HttpStatus.CONFLICT, "IDENTITY_CONFLICT", error.message.orEmpty(), request)

    @ExceptionHandler(
        UnknownServiceException::class,
        UnknownBindingException::class,
        UnknownAliasException::class,
        NoSuchElementException::class,
    )
    fun serviceNotFound(error: RuntimeException, request: HttpServletRequest) =
        problem(HttpStatus.NOT_FOUND, "SERVICE_NOT_FOUND", error.message.orEmpty(), request)

    @ExceptionHandler(CatalogNotReadyException::class)
    fun notReady(error: CatalogNotReadyException, request: HttpServletRequest) =
        problem(HttpStatus.CONFLICT, "CATALOG_NOT_READY", error.message.orEmpty(), request)

    @ExceptionHandler(DuplicateCatalogRevisionException::class)
    fun duplicateRevision(error: DuplicateCatalogRevisionException, request: HttpServletRequest) =
        problem(HttpStatus.CONFLICT, "DUPLICATE_CATALOG_REVISION", error.message.orEmpty(), request)

    @ExceptionHandler(SavedMapVersionConflictException::class)
    fun savedMapConflict(error: SavedMapVersionConflictException, request: HttpServletRequest) =
        problem(HttpStatus.CONFLICT, "SAVED_MAP_VERSION_CONFLICT", error.message.orEmpty(), request).apply {
            setProperty("savedMapId", error.savedMapId)
            setProperty("expectedVersion", error.expectedVersion)
            setProperty("actualVersion", error.actualVersion)
        }

    @ExceptionHandler(OpenApiProfileVersionConflictException::class)
    fun openApiProfileConflict(error: OpenApiProfileVersionConflictException, request: HttpServletRequest) =
        problem(HttpStatus.CONFLICT, "OPENAPI_PROFILE_VERSION_CONFLICT", error.message.orEmpty(), request).apply {
            setProperty("expectedVersion", error.expectedVersion)
            setProperty("actualVersion", error.actualVersion)
        }

    @ExceptionHandler(SavedMapStateTooLargeException::class)
    fun savedMapStateTooLarge(error: SavedMapStateTooLargeException, request: HttpServletRequest) =
        problem(HttpStatus.PAYLOAD_TOO_LARGE, "SAVED_MAP_STATE_TOO_LARGE", error.message.orEmpty(), request)

    @ExceptionHandler(InvalidArchiveException::class)
    fun invalidArchive(error: InvalidArchiveException, request: HttpServletRequest) =
        problem(HttpStatus.UNPROCESSABLE_ENTITY, error.code, error.message.orEmpty(), request)

    @ExceptionHandler(CatalogImportException::class)
    fun invalidCatalog(error: CatalogImportException, request: HttpServletRequest) =
        problem(HttpStatus.UNPROCESSABLE_ENTITY, error.code, error.message.orEmpty(), request)

    @ExceptionHandler(
        IllegalArgumentException::class,
        MethodArgumentNotValidException::class,
        HttpMessageNotReadableException::class,
    )
    fun badRequest(error: Exception, request: HttpServletRequest) =
        problem(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", invalidRequestDetail(error), request)

    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun tooLarge(error: MaxUploadSizeExceededException, request: HttpServletRequest) =
        problem(HttpStatus.PAYLOAD_TOO_LARGE, "ARCHIVE_TOO_LARGE", error.message.orEmpty(), request)

    @ExceptionHandler(ResponseStatusException::class)
    fun responseStatus(error: ResponseStatusException, request: HttpServletRequest) =
        problem(
            HttpStatus.valueOf(error.statusCode.value()),
            "RESOURCE_NOT_FOUND",
            error.reason ?: error.message,
            request,
        )

    private fun problem(
        status: HttpStatus,
        code: String,
        detail: String,
        request: HttpServletRequest,
    ): ProblemDetail = ProblemDetail.forStatusAndDetail(status, detail).apply {
        title = status.reasonPhrase
        type = URI.create("https://service-map/errors/${code.lowercase().replace('_', '-')}")
        instance = URI.create(request.requestURI)
        setProperty("code", code)
    }

    private fun invalidRequestDetail(error: Exception): String = when (error) {
        is HttpMessageNotReadableException -> "Request body is malformed or contains unsupported values"
        is MethodArgumentNotValidException -> error.bindingResult.fieldErrors
            .joinToString("; ") { fieldError -> "${fieldError.field}: ${fieldError.defaultMessage}" }
            .ifEmpty { "Request validation failed" }
        else -> error.message ?: "Invalid request"
    }
}
