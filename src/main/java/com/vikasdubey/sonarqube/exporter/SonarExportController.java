package com.vikasdubey.sonarqube.exporter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/sonar")
public class SonarExportController {
    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SonarIssueClient client;
    private final SonarExcelWriter excel;
    private final String version;

    @Autowired
    public SonarExportController(
            SonarIssueClient client,
            SonarExcelWriter excel,
            @Value("${app.version:dev}") String version
    ) {
        this.client = client;
        this.excel = excel;
        this.version = version.replaceFirst("-SNAPSHOT$", "");
    }

    public SonarExportController(SonarIssueClient client, SonarExcelWriter excel) {
        this(client, excel, "dev");
    }

    @GetMapping("/config")
    public Map<String, Object> config() {
        return Map.of("remoteOnly", client.remoteOnly(), "version", version);
    }

    @GetMapping("/version")
    public Map<String, String> version() {
        return Map.of("version", version);
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    @PostMapping("/summary")
    public SonarIssueSummary summary(@RequestBody SonarExportRequest request) {
        return SonarIssueSummary.from(fetch(request));
    }

    @PostMapping("/export")
    public ResponseEntity<byte[]> export(@RequestBody SonarExportRequest request) {
        var issues = fetch(request);
        var safeProjectName = request.projectName().trim().replaceAll("[^A-Za-z0-9._-]", "_");
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"sonarqube-" + safeProjectName + "-issues.xlsx\"")
                .body(excel.write(request.sonarUrl(), request.projectKey(), request.projectName(), issues, SonarIssueSummary.from(issues)));
    }

    @ExceptionHandler(SonarApiException.class)
    public ResponseEntity<Map<String, String>> sonarError(SonarApiException exception) {
        return ResponseEntity.status(exception.status()).body(Map.of("error", exception.getMessage()));
    }

    private java.util.List<SonarIssue> fetch(SonarExportRequest request) {
        if (request == null || request.projectName() == null || request.projectName().isBlank()) {
            throw new SonarApiException(org.springframework.http.HttpStatus.BAD_REQUEST, "Enter a project name.");
        }
        return client.fetchIssues(request.sonarUrl(), request.token(), request.projectKey());
    }
}
