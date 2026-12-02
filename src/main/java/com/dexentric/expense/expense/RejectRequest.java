package com.dexentric.expense.expense;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** Body of POST /api/expenses/{id}/reject. The comment is required; a blank one gets a 400. */
public record RejectRequest(
        @Schema(description = "Why the expense is rejected", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank String comment) {
}
