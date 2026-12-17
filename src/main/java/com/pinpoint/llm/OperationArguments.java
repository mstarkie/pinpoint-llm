package com.pinpoint.llm;

import java.util.List;

public record OperationArguments(String reportTitle, String templateId, String destinationId,
        String fileName, List<String> recipients, String subject, String message) {
    public OperationArguments { if (recipients != null) recipients = List.copyOf(recipients); }
}
