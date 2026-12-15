package com.pinpoint.llm;

/** Implement this interface to replace the LLM runtime without changing the REST contract. */
public interface ObservationReviewProvider {
    String review(ObservationReviewRequest observation);
}
