package com.pinpoint.llm;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/observation-reviews")
public class ObservationReviewController {
	private static final Logger log = LoggerFactory.getLogger(ObservationReviewController.class);
    private final ObservationReviewProvider provider;

    public ObservationReviewController(ObservationReviewProvider provider) {
        this.provider = provider;
    }

    @PostMapping
    public ObservationReviewResponse review(@Valid @RequestBody ObservationReviewRequest observation) {
    	log.info("LMM review request received");
        return new ObservationReviewResponse(observation.markerId(), provider.review(observation), Instant.now());
    }
}
