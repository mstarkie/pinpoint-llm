package com.pinpoint.llm;

import java.time.Instant;
import java.util.UUID;

/** Stored server-side; report identifiers and the marker snapshot are never supplied by the model. */
public record OperationProposal(UUID proposalId, OperationProposalRequest.Operation operation,
        ObservationReviewRequest marker, UUID reportId, UUID uploadId, OperationArguments arguments,
        Instant createdAt, Instant expiresAt) { }
