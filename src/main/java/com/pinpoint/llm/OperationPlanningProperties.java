package com.pinpoint.llm;

import java.time.Duration;
import java.util.List;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("pinpoint.llm.operations")
public record OperationPlanningProperties(@NotBlank @Size(max = 100) String templateId,
        @NotBlank @Size(max = 200) String destinationId,
        @NotEmpty @Size(max = 20) List<@NotBlank @Email @Size(max = 254) String> emailRecipients,
        @NotNull Duration proposalTtl, boolean think) {
    public OperationPlanningProperties {
        if (emailRecipients != null) emailRecipients = List.copyOf(emailRecipients);
        if (proposalTtl != null && (proposalTtl.isZero() || proposalTtl.isNegative()))
            throw new IllegalArgumentException("proposal-ttl must be positive");
    }
}
