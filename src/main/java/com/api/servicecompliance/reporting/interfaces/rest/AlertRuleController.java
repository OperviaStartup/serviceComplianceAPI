package com.api.servicecompliance.reporting.interfaces.rest;

import com.api.servicecompliance.authentication.application.AuthService;
import com.api.servicecompliance.reporting.application.AlertRuleService;
import com.api.servicecompliance.shared.web.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/alert-rules")
@Tag(name = "Alert rules", description = "Configuración empresarial de alertas operativas")
@SecurityRequirement(name = "bearerAuth")
public class AlertRuleController {
    private final AlertRuleService alertRules;
    private final AuthService auth;

    public AlertRuleController(AlertRuleService alertRules, AuthService auth) {
        this.alertRules = alertRules;
        this.auth = auth;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Crear una regla de alerta")
    @ApiResponse(responseCode = "201", description = "Regla creada")
    @ApiResponse(responseCode = "400", description = "Regla inválida",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Administrador no autorizado",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Sede no encontrada",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "La regla ya existe",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public AlertRuleService.AlertRuleResponse create(
            @Valid @RequestBody AlertRuleService.CreateAlertRuleRequest request, Principal principal) {
        return alertRules.create(request, auth.currentUser(principal.getName()));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Listar las reglas de la empresa autenticada")
    public List<AlertRuleService.AlertRuleResponse> list(Principal principal) {
        return alertRules.list(auth.currentUser(principal.getName()));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Actualizar o desactivar una regla de alerta")
    @ApiResponse(responseCode = "200", description = "Regla actualizada")
    @ApiResponse(responseCode = "404", description = "Regla no encontrada",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "Versión desactualizada",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public AlertRuleService.AlertRuleResponse update(
            @PathVariable Long id, @Valid @RequestBody AlertRuleService.UpdateAlertRuleRequest request,
            Principal principal) {
        return alertRules.update(id, request, auth.currentUser(principal.getName()));
    }
}
