package com.api.servicecompliance.reporting.domain.model;

import java.util.List;

public record ComplianceReport(String siteName, List<ServiceOption> services, long obligations,
                               Evaluations evaluations, Exceptions exceptions, CorrectiveActions correctiveActions) {
    public record ServiceOption(long id, String name) {}

    public record Evaluations(long compliant, long exceptionAccepted, long nonCompliant, long pending,
                              long withoutSubmission) {}

    public record Exceptions(long recorded, long affectedObligations) {}

    public record CorrectiveActions(long total, long open, long awaitingVerification, long closed, long overdue) {}
}
