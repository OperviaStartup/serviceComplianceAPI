package com.api.servicecompliance.compliance.interfaces.rest;

import com.api.servicecompliance.authentication.application.AuthService;
import com.api.servicecompliance.compliance.application.ComplianceTimelineService;
import com.api.servicecompliance.shared.web.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/v1/compliance-cases")
@Tag(name = "Compliance timeline", description = "Historia ordenada e inmutable del caso")
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('SUPERVISOR')")
public class ComplianceTimelineController {
    private final ComplianceTimelineService timelines;
    private final AuthService auth;

    public ComplianceTimelineController(ComplianceTimelineService timelines, AuthService auth) {
        this.timelines = timelines;
        this.auth = auth;
    }

    @GetMapping("/{caseId}/timeline")
    @Operation(summary = "Consultar el timeline completo de un caso",
            description = "Orden estable por timestamp, tipo e ID. El cursor opaco conserva el snapshot asOf.")
    @ApiResponse(responseCode = "200", description = "Página autorizada del timeline")
    @ApiResponse(responseCode = "400", description = "Límite o cursor inválido",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Se requiere un supervisor activo",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Caso inexistente o fuera del alcance",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public ComplianceTimelineService.TimelinePage get(
            @PathVariable Long caseId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit,
            Principal principal) {
        return timelines.get(caseId, cursor, limit, auth.currentUser(principal.getName()));
    }
}
