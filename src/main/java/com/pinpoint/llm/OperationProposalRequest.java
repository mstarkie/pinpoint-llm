package com.pinpoint.llm;

import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record OperationProposalRequest(@NotNull Operation operation,
        @Valid @NotNull ObservationReviewRequest marker, UUID reportId, UUID uploadId) {
    public enum Operation { createInspectionReport, uploadInspectionReport, emailInspectionReport }
}
