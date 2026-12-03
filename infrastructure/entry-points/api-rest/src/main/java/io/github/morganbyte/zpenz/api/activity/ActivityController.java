package io.github.morganbyte.zpenz.api.activity;

import io.github.morganbyte.zpenz.model.event.EventType;
import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.usecase.event.ActivityUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/activity")
@Tag(name = "Actividad", description = "Lo que pasó en el libro en los últimos 30 días. Puede tardar en aparecer (ADR-0011).")
public class ActivityController {

    private final ActivityUseCase activity;

    public ActivityController(ActivityUseCase activity) {
        this.activity = activity;
    }

    @Schema(name = "ActivityItem")
    public record ItemResponse(
            UUID id, EventType type,
            @Schema(description = "La cuenta o el asiento del que se trata.") UUID resourceId,
            Instant occurredAt) {

        static ItemResponse of(LedgerEvent event) {
            return new ItemResponse(event.id(), event.type(), event.resourceId(), event.occurredAt());
        }
    }

    @Schema(name = "ActivityList")
    public record ListResponse(List<ItemResponse> items) {
    }

    @GetMapping
    @Operation(operationId = "listActivity", summary = "Ver la actividad reciente", description = "Lo más reciente primero.")
    @ApiResponse(responseCode = "200", description = "La actividad.")
    @ApiResponse(responseCode = "400", description = "`validation-failed`.",
            content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public ListResponse list(
            @Parameter(description = "Cuántos, de 1 a " + ActivityUseCase.MAX_LIMIT + ".")
            @RequestParam(name = "limit", defaultValue = "" + ActivityUseCase.DEFAULT_LIMIT)
            @Min(value = 1, message = "debe ser al menos {value}") @Max(value = ActivityUseCase.MAX_LIMIT, message = "no puede pasar de {value}")
            int limit,
            OwnerId owner) {
        return new ListResponse(activity.latest(owner, limit).stream().map(ItemResponse::of).toList());
    }
}
