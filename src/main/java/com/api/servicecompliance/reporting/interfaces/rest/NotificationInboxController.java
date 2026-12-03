package com.api.servicecompliance.reporting.interfaces.rest;

import com.api.servicecompliance.authentication.application.AuthService;
import com.api.servicecompliance.reporting.application.NotificationInboxService;
import com.api.servicecompliance.reporting.domain.model.NotificationType;
import com.api.servicecompliance.shared.web.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications", description = "Bandeja aislada del destinatario autenticado")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasAnyRole('OPERATOR','SUPERVISOR')")
public class NotificationInboxController {
    private final NotificationInboxService inbox;
    private final AuthService auth;

    public NotificationInboxController(NotificationInboxService inbox, AuthService auth) {
        this.inbox = inbox;
        this.auth = auth;
    }

    @GetMapping
    @Operation(summary = "Listar mis notificaciones",
            description = "Cursor opaco ligado al destinatario y filtros. unreadCount usa los mismos filtros y asOf.")
    @ApiResponse(responseCode = "200", description = "Página de notificaciones autorizadas")
    @ApiResponse(responseCode = "400", description = "Filtro o cursor inválido",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Rol no permitido",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public NotificationInboxService.NotificationPage list(
            @RequestParam(name = "type", required = false) Set<NotificationType> types,
            @RequestParam(required = false) Boolean read,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit,
            Principal principal) {
        return inbox.list(types, read, cursor, limit, auth.currentUser(principal.getName()));
    }

    @PatchMapping("/{notificationId}")
    @Operation(summary = "Cambiar el estado leído de mi notificación")
    @ApiResponse(responseCode = "200", description = "Estado actualizado de forma idempotente")
    @ApiResponse(responseCode = "404", description = "Notificación ajena o inexistente",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public NotificationInboxService.NotificationReadState setRead(
            @PathVariable String notificationId,
            @Valid @RequestBody ReadCommand command,
            Principal principal) {
        return inbox.setRead(notificationId, command.read(), auth.currentUser(principal.getName()));
    }

    public record ReadCommand(@NotNull Boolean read) {}
}
