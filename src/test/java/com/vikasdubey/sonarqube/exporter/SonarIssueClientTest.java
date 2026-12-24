package com.vikasdubey.sonarqube.exporter;

import com.sun.net.httpserver.HttpServer;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

class SonarIssueClientTest {
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private CloseableHttpClient httpClient;
    private int responseStatus;
    private String responseBody;
    private SonarIssueClient client;

    private static String page(int total, List<String> issues) {
        return "{\"paging\":{\"total\":" + total + "},\"issues\":[" + String.join(",", issues) + "]}";
    }

    private static List<String> issues(int count, String type) {
        var issues = new ArrayList<String>(count);
        for (int i = 0; i < count; i++) {
            issues.add("{\"type\":\"" + type + "\",\"severity\":\"MAJOR\",\"component\":\"project:File.java\",\"line\":1,\"message\":\"Issue " + i + "\"}");
        }
        return issues;
    }

    private static DnsResolver resolverFor(String ipAddress) {
        return new DnsResolver() {
            @Override
            public InetAddress[] resolve(String host) throws UnknownHostException {
                return new InetAddress[]{InetAddress.getByName(ipAddress)};
            }

            @Override
            public String resolveCanonicalHostname(String host) {
                return host;
            }
        };
    }

    @BeforeEach
    void startMockSonar() throws IOException {
        responseStatus = 200;
        responseBody = page(0, List.of());
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/issues/search", exchange -> {
            requests.add(exchange.getRequestURI().getRawQuery() + "|" + exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        server.start();
        httpClient = HttpClients.createDefault();
        client = new SonarIssueClient(new ObjectMapper(), httpClient, false);
    }

    @AfterEach
    void stopMockSonar() {
        server.stop(0);
        try {
            httpClient.close();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void requestsEveryPageUsingCurrentSonarParametersAndBearerToken() {
        responseBody = page(501, issues(500, "CODE_SMELL"));
        var firstPageBody = responseBody;
        server.removeContext("/api/issues/search");
        server.createContext("/api/issues/search", exchange -> {
            requests.add(exchange.getRequestURI().getRawQuery() + "|" + exchange.getRequestHeaders().getFirst("Authorization"));
            int status = 200;
            String body = exchange.getRequestURI().getRawQuery().contains("p=2")
                    ? page(501, issues(1, "BUG")) : firstPageBody;
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (var output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });

        var issues = client.fetchIssues(baseUrl(), "never-log-this-token", "sample project");

        assertEquals(501, issues.size());
        assertEquals(2, requests.size());
        assertTrue(requests.getFirst().contains("components=sample+project"));
        assertTrue(requests.get(0).contains("issueStatuses=OPEN%2CCONFIRMED"));
        assertTrue(requests.get(0).contains("ps=500&p=1"));
        assertTrue(requests.get(1).contains("ps=500&p=2"));
        assertTrue(requests.get(0).endsWith("|Bearer never-log-this-token"));
    }

    @Test
    void retainsIssueWithoutLineAndCountsItInSummary() {
        responseBody = page(1, List.of(
                "{\"key\":\"AX-123\",\"issueStatus\":\"OPEN\",\"type\":\"VULNERABILITY\",\"severity\":\"CRITICAL\","
                        + "\"rule\":\"java:S1234\",\"component\":\"app:src/App.java\",\"message\":\"Review this issue\","
                        + "\"assignee\":\"developer\",\"effort\":\"5min\",\"author\":\"scanner\","
                        + "\"tags\":[\"security\",\"cwe\"],\"creationDate\":\"2026-12-01T10:00:00+0000\","
                        + "\"updateDate\":\"2026-12-02T10:00:00+0000\"}"
        ));

        var issues = client.fetchIssues(baseUrl(), "token", "project");
        var summary = SonarIssueSummary.from(issues);

        assertEquals(1, issues.size());
        assertNull(issues.getFirst().line());
        assertEquals(1, summary.total());
        assertEquals(1L, summary.bySeverity().get("CRITICAL"));
        assertEquals(1L, summary.byType().get("VULNERABILITY"));
        assertEquals("AX-123", issues.getFirst().key());
        assertEquals("OPEN", issues.getFirst().status());
        assertEquals("java:S1234", issues.getFirst().rule());
        assertEquals(List.of("security", "cwe"), issues.getFirst().tags());
        assertEquals("developer", issues.getFirst().assignee());
        assertEquals("5min", issues.getFirst().effort());
    }

    @Test
    void reportsBadToken() {
        responseStatus = 401;
        responseBody = "{\"errors\":[{\"msg\":\"Not authorized\"}]}";

        var error = assertThrows(SonarApiException.class, () -> client.fetchIssues(baseUrl(), "bad-token", "project"));

        assertEquals(HttpStatus.UNAUTHORIZED, error.status());
        assertTrue(error.getMessage().contains("token"));
    }

    @Test
    void reportsMissingPermissionAndUnknownProjectClearly() {
        responseStatus = 403;
        var permission = assertThrows(SonarApiException.class, () -> client.fetchIssues(baseUrl(), "token", "project"));
        assertEquals(HttpStatus.FORBIDDEN, permission.status());
        assertTrue(permission.getMessage().contains("permission"));

        responseStatus = 404;
        var project = assertThrows(SonarApiException.class, () -> client.fetchIssues(baseUrl(), "token", "missing"));
        assertEquals(HttpStatus.NOT_FOUND, project.status());
        assertTrue(project.getMessage().contains("project key"));
    }

    @Test
    void reportsUnreachableSonarQubeClearly() {
        var error = assertThrows(SonarApiException.class, () -> client.fetchIssues("http://127.0.0.1:1", "token", "project"));

        assertEquals(HttpStatus.BAD_GATEWAY, error.status());
        assertTrue(error.getMessage().contains("unreachable"));
    }

    @Test
    void refusesPotentiallyCappedResultsInsteadOfExportingPartialList() {
        responseBody = page(10_000, List.of());

        var error = assertThrows(SonarApiException.class, () -> client.fetchIssues(baseUrl(), "token", "project"));

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, error.status());
        assertTrue(error.getMessage().contains("10,000-result"));
        assertEquals(1, requests.size());
    }

    @Test
    void refusesOversizedSonarResponses() {
        responseBody = "x".repeat(10 * 1024 * 1024 + 1);

        var error = assertThrows(SonarApiException.class,
                () -> client.fetchIssues(baseUrl(), "token", "project"));

        assertEquals(HttpStatus.BAD_GATEWAY, error.status());
        assertTrue(error.getMessage().contains("too large"));
    }

    @Test
    void hostedModeRequiresHttpsAndRejectsNonPublicDnsResults() {
        var httpClientForHostedMode = new SonarIssueClient(
                new ObjectMapper(), httpClient, true, resolverFor("10.0.0.12"));
        var http = assertThrows(SonarApiException.class,
                () -> httpClientForHostedMode.fetchIssues("http://sonar.example", "token", "project"));

        assertEquals(HttpStatus.BAD_REQUEST, http.status());
        assertTrue(http.getMessage().contains("HTTPS"));
        for (String address : List.of(
                "10.0.0.12", "169.254.169.254", "192.0.2.1", "::1", "fc00::1",
                "::ffff:127.0.0.1", "2002:7f00:1::1", "2001:db8::1"
        )) {
            var clientForAddress = new SonarIssueClient(
                    new ObjectMapper(), httpClient, true, resolverFor(address));
            var rejected = assertThrows(SonarApiException.class,
                    () -> clientForAddress.fetchIssues("https://sonar.example", "token", "project"), address);
            assertEquals(HttpStatus.BAD_REQUEST, rejected.status(), address);
            assertTrue(rejected.getMessage().contains("publicly reachable"), address);
        }
    }

    @Test
    void hostedModeAcceptsPublicHttpsDestinationWithoutMakingARequestWhenTokenIsMissing() {
        DnsResolver publicResolver = resolverFor("93.184.216.34");
        var hostedClient = new SonarIssueClient(new ObjectMapper(), httpClient, true, publicResolver);

        var missingToken = assertThrows(SonarApiException.class, () -> hostedClient.fetchIssues("https://sonar.example", "", "project"));

        assertEquals(HttpStatus.BAD_REQUEST, missingToken.status());
        assertTrue(missingToken.getMessage().contains("token"));
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
