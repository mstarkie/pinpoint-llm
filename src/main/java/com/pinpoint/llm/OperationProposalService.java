package com.pinpoint.llm;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class OperationProposalService {
    private final OperationProposalProvider provider;
    private final OperationPlanningProperties properties;
    private final Map<UUID, OperationProposal> proposals = new HashMap<>();

    public OperationProposalService(OperationProposalProvider provider, OperationPlanningProperties properties) {
        this.provider = provider;
        this.properties = properties;
    }

    public OperationProposal create(OperationProposalRequest request) {
        if (request.operation() != OperationProposalRequest.Operation.createInspectionReport && request.reportId() == null)
            throw new ReviewException(HttpStatus.BAD_REQUEST, "Create a report for this marker before uploading or emailing it.", null);
        if (request.operation() == OperationProposalRequest.Operation.createInspectionReport &&
                (request.reportId() != null || request.uploadId() != null))
            throw new ReviewException(HttpStatus.BAD_REQUEST, "Report creation must not reference a previous report or upload.", null);
        if (request.operation() == OperationProposalRequest.Operation.uploadInspectionReport && request.uploadId() != null)
            throw new ReviewException(HttpStatus.BAD_REQUEST, "Upload proposals must not reference a previous upload.", null);
        var draft = provider.propose(request);
        validate(request, draft);
        Instant now = Instant.now();
        var proposal = new OperationProposal(UUID.randomUUID(), request.operation(), request.marker(), request.reportId(),
                request.uploadId(), draft.arguments(), now, now.plus(properties.proposalTtl()));
        synchronized (proposals) {
            proposals.values().removeIf(existing -> !existing.expiresAt().isAfter(now));
            if (proposals.size() >= 100) throw new ReviewException(HttpStatus.SERVICE_UNAVAILABLE, "Too many pending proposals. Try again later.", null);
            proposals.put(proposal.proposalId(), proposal);
        }
        return proposal;
    }

    private void validate(OperationProposalRequest request, OperationProposalProvider.Draft draft) {
        if (draft == null || draft.operation() != request.operation() || draft.arguments() == null) invalid();
        var args = draft.arguments();
        switch (request.operation()) {
            case createInspectionReport -> {
                if (!text(args.reportTitle(), 200) || !properties.templateId().equals(args.templateId())) invalid();
            }
            case uploadInspectionReport -> {
                if (!properties.destinationId().equals(args.destinationId()) || !text(args.fileName(), 200) ||
                        !args.fileName().matches("[A-Za-z0-9][A-Za-z0-9._ -]*\\.docx") || args.fileName().contains("..")) invalid();
            }
            case emailInspectionReport -> {
                if (!text(args.subject(), 200) || !text(args.message(), 10000) || args.recipients() == null ||
                        args.recipients().isEmpty() || args.recipients().size() != properties.emailRecipients().size() ||
                        !new HashSet<>(args.recipients()).equals(new HashSet<>(properties.emailRecipients()))) invalid();
            }
        }
    }

    private boolean text(String value, int max) { return value != null && !value.isBlank() && value.length() <= max; }
    private void invalid() { throw new ReviewException(HttpStatus.BAD_GATEWAY, "The model proposed unsupported or incomplete arguments. Nothing was executed.", null); }

    public OperationProposal get(UUID id) {
        synchronized (proposals) {
            var proposal = proposals.get(id);
            if (proposal == null) throw new ReviewException(HttpStatus.NOT_FOUND, "Operation proposal was not found or was canceled.", null);
            if (!proposal.expiresAt().isAfter(Instant.now())) {
                proposals.remove(id);
                throw new ReviewException(HttpStatus.GONE, "Operation proposal has expired. Request a new proposal.", null);
            }
            return proposal;
        }
    }

    public void cancel(UUID id) { synchronized (proposals) { proposals.remove(id); } }
}
