package com.vikasdubey.sonarqube.exporter;

public record SonarExportRequest(
        String sonarUrl,
        String token,
        String projectKey,
        String projectName
) {
}
