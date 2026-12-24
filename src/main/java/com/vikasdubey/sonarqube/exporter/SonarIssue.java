package com.vikasdubey.sonarqube.exporter;

import java.util.List;

public record SonarIssue(
    String key,
    String status,
    String type,
    String severity,
    String rule,
    String component,
    Integer line,
    String message,
    String assignee,
    String effort,
    String author,
    List<String> tags,
    String creationDate,
    String updateDate
) {
    public SonarIssue {
        tags = List.copyOf(tags);
    }
}
