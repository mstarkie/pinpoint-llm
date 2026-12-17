package com.pinpoint.llm;

import java.util.UUID;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/operation-proposals")
public class OperationProposalController {
    private static final Logger log = LoggerFactory.getLogger(OperationProposalController.class);
    private final OperationProposalService proposals;
    public OperationProposalController(OperationProposalService proposals) { this.proposals = proposals; }
    @PostMapping
    public OperationProposal propose(@Valid @RequestBody OperationProposalRequest request) {
        long started = System.nanoTime();
        log.info("Operation request received: operation={}, markerId={}", request.operation(), request.marker().markerId());
        try {
            var proposal = proposals.create(request);
            log.info("Operation proposal returned: operation={}, markerId={}, proposalId={}, elapsedMs={}",
                    request.operation(), request.marker().markerId(), proposal.proposalId(),
                    (System.nanoTime() - started) / 1_000_000);
            return proposal;
        } catch (RuntimeException exception) {
            log.warn("Operation proposal failed: operation={}, markerId={}, elapsedMs={}, reason={}",
                    request.operation(), request.marker().markerId(), (System.nanoTime() - started) / 1_000_000,
                    exception.getMessage());
            throw exception;
        }
    }
    @GetMapping("/{id}")
    public OperationProposal get(@PathVariable("id") UUID id) { return proposals.get(id); }
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable("id") UUID id) { proposals.cancel(id); }
}
