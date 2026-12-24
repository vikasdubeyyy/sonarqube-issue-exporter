package com.vikasdubey.sonarqube.exporter;

import java.util.Map;

public record SonarIssueSummary(
        int total,
        Map<String, Long> bySeverity,
        Map<String, Long> byType
) {
    public SonarIssueSummary {
        bySeverity = Map.copyOf(bySeverity);
        byType = Map.copyOf(byType);
    }

    public static SonarIssueSummary from(Iterable<SonarIssue> issues) {
        var severities = new java.util.TreeMap<String, Long>();
        var types = new java.util.TreeMap<String, Long>();
        int total = 0;
        for (SonarIssue issue : issues) {
            severities.merge(valueOrUnknown(issue.severity()), 1L, Long::sum);
            types.merge(valueOrUnknown(issue.type()), 1L, Long::sum);
            total++;
        }
        return new SonarIssueSummary(total, severities, types);
    }

    private static String valueOrUnknown(String value) {
        return value == null || value.isBlank() ? "UNKNOWN" : value;
    }
}
