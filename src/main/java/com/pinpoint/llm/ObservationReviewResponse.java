package com.pinpoint.llm;

import java.time.Instant;
import java.util.UUID;

public record ObservationReviewResponse(UUID markerId, String feedback, Instant reviewedAt) { }
