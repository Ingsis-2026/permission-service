package com.ingsis.permission.permissions

import com.ingsis.permission.observability.withLogContext
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

data class PermissionRequest(
    val snippetId: UUID,
    @field:NotBlank val userId: String,
    val role: Role,
)

data class PermissionResponse(
    val snippetId: UUID,
    val userId: String,
    val role: Role,
)

/**
 * Cada cambio y cada consulta de permisos queda en el log (INFO) con el snippet, el usuario y el rol en el MDC,
 * además de la línea del pedido ([com.ingsis.permission.observability.AccessLogFilter]): siguiendo el `requestId`
 * de un pedido se ve qué le respondió permission-service a snippet-service. Un permiso que no existe es una
 * respuesta esperada (alguien abre un snippet que no le compartieron), pero también va en INFO: es lo que explica
 * un 403 en snippet-service.
 */
@RestController
class PermissionController(
    private val repository: PermissionRepository,
) {
    @PostMapping("/permissions")
    @ResponseStatus(HttpStatus.CREATED)
    fun grant(
        @Valid @RequestBody request: PermissionRequest,
    ): PermissionResponse =
        withLogContext(SNIPPET_ID to request.snippetId, USER_ID to request.userId, "role" to request.role) {
            if (repository.existsBySnippetIdAndUserId(request.snippetId, request.userId)) {
                log.info("El usuario ya tenía un permiso sobre el snippet: no se cambia")
                throw PermissionAlreadyExistsException(request.snippetId, request.userId)
            }
            val permission = repository.save(Permission(request.snippetId, request.userId, request.role))
            log.info("Se otorgó el permiso {} al usuario {}", request.role, request.userId)
            permission.toResponse()
        }

    /** El rol del usuario sobre el snippet, o 404 si no tiene ninguno. */
    @GetMapping("/permissions")
    fun find(
        @RequestParam snippetId: UUID,
        @RequestParam userId: String,
    ): PermissionResponse =
        withLogContext(SNIPPET_ID to snippetId, USER_ID to userId) {
            val permission = repository.findBySnippetIdAndUserId(snippetId, userId)
            if (permission == null) {
                log.info("El usuario {} no tiene permisos sobre el snippet", userId)
                throw PermissionNotFoundException(snippetId, userId)
            }
            withLogContext("role" to permission.role) {
                log.info("El usuario {} tiene el permiso {} sobre el snippet", userId, permission.role)
            }
            permission.toResponse()
        }

    /**
     * US5: los permisos de un usuario sobre todos sus snippets, para listar los que puede ver.
     * Con [role] se queda solo con los que creó (`OWNER`) o con los que le compartieron (`READ`).
     */
    @GetMapping("/permissions/snippets")
    fun findByUser(
        @RequestParam userId: String,
        @RequestParam(required = false) role: Role?,
    ): List<PermissionResponse> {
        val permissions = if (role == null) repository.findAllByUserId(userId) else repository.findAllByUserIdAndRole(userId, role)
        withLogContext(USER_ID to userId, "role" to role, "snippets" to permissions.size) {
            log.info("El usuario {} puede ver {} snippets", userId, permissions.size)
        }
        return permissions.map { it.toResponse() }
    }

    /**
     * Se borró el snippet: nadie tiene más permisos sobre él. Es idempotente, así que un snippet
     * sin permisos, o del que ya se borraron, también responde 204.
     */
    @DeleteMapping("/permissions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun revokeAll(
        @RequestParam snippetId: UUID,
    ) {
        val revoked = repository.deleteAllBySnippetId(snippetId)
        withLogContext(SNIPPET_ID to snippetId, "revoked" to revoked) { log.info("Se revocaron {} permisos del snippet", revoked) }
    }

    private fun Permission.toResponse() = PermissionResponse(snippetId, userId, role)

    private companion object {
        const val SNIPPET_ID = "snippetId"
        const val USER_ID = "userId"
        val log: Logger = LoggerFactory.getLogger(PermissionController::class.java)
    }
}

class PermissionAlreadyExistsException(
    snippetId: UUID,
    userId: String,
) : RuntimeException("El usuario $userId ya tiene un permiso sobre el snippet $snippetId")

class PermissionNotFoundException(
    snippetId: UUID,
    userId: String,
) : RuntimeException("El usuario $userId no tiene permisos sobre el snippet $snippetId")
