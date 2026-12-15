package com.pinpoint.llm;

import java.util.UUID;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The public API uses observation fields, with no model or vendor settings. */
public record ObservationReviewRequest(
        @NotNull UUID markerId,
        @NotBlank @Size(max = 200) String title,
        @NotNull Severity severity,
        @NotNull Status status,
        @NotBlank @Size(max = 20000) String notes) {

    public enum Severity { Low, Medium, High, Critical }
    public enum Status { Open, InProgress, Blocked, Closed }
}
