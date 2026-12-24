package com.vikasdubey.sonarqube.exporter;

import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.StreamSupport;

@Service
public class SonarIssueClient {
    private static final int PAGE_SIZE = 500;
    private static final int RESULT_LIMIT = 10_000;
    private static final int MAX_RESPONSE_BYTES = 10 * 1024 * 1024;

    private final CloseableHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final boolean remoteOnly;
    private final DnsResolver dnsResolver;

    @Autowired
    public SonarIssueClient(ObjectMapper objectMapper, @Value("${sonar.export.remote-only:false}") boolean remoteOnly) {
        this(objectMapper, createHttpClient(remoteOnly), remoteOnly,
                new AddressResolvingDnsResolver(remoteOnly));
    }

    SonarIssueClient(ObjectMapper objectMapper, CloseableHttpClient httpClient, boolean remoteOnly) {
        this(objectMapper, httpClient, remoteOnly,
                new AddressResolvingDnsResolver(remoteOnly));
    }

    SonarIssueClient(ObjectMapper objectMapper, CloseableHttpClient httpClient, boolean remoteOnly, DnsResolver dnsResolver) {
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.remoteOnly = remoteOnly;
        this.dnsResolver = dnsResolver;
    }

    private static CloseableHttpClient createHttpClient(boolean remoteOnly) {
        DnsResolver dnsResolver = new AddressResolvingDnsResolver(remoteOnly);
        var connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(dnsResolver)
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.ofSeconds(5))
                        .build())
                .build();
        return HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setResponseTimeout(Timeout.ofSeconds(30))
                        .build())
                .disableRedirectHandling()
                .build();
    }

    private static void validate(String sonarUrl, String token, String projectKey, boolean remoteOnly, DnsResolver dnsResolver) {
        if (sonarUrl == null || sonarUrl.isBlank()) {
            throw new SonarApiException(HttpStatus.BAD_REQUEST, "Enter a SonarQube URL.");
        }
        try {
            URI uri = URI.create(sonarUrl.strip());
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
                throw new IllegalArgumentException();
            }
            if (remoteOnly) {
                if (!"https".equalsIgnoreCase(uri.getScheme())) {
                    throw new SonarApiException(HttpStatus.BAD_REQUEST,
                            "The hosted exporter requires a publicly reachable SonarQube URL using HTTPS. For private or local servers, run the exporter in your own network.");
                }
                InetAddress[] addresses = dnsResolver.resolve(uri.getHost());
                if (addresses.length == 0) {
                    throw new UnknownHostException();
                }
                for (InetAddress address : addresses) {
                    if (isNonPublicAddress(address)) {
                        throw new SonarApiException(HttpStatus.BAD_REQUEST,
                                "The hosted exporter requires a publicly reachable SonarQube URL using HTTPS. For private or local servers, run the exporter in your own network.");
                    }
                }
            }
        } catch (UnknownHostException e) {
            throw new SonarApiException(HttpStatus.BAD_REQUEST,
                    "The hosted exporter could not resolve a public SonarQube server. For private or local servers, run the exporter in your own network.");
        } catch (IllegalArgumentException e) {
            throw new SonarApiException(HttpStatus.BAD_REQUEST, "Enter a valid SonarQube URL without credentials or query parameters.");
        }
        if (token == null || token.isBlank()) {
            throw new SonarApiException(HttpStatus.BAD_REQUEST, "Enter a SonarQube token.");
        }
        if (projectKey == null || projectKey.isBlank()) {
            throw new SonarApiException(HttpStatus.BAD_REQUEST, "Enter a project key.");
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asString();
    }

    private static String firstText(JsonNode node) {
        for (String field : new String[]{"issueStatus", "status"}) {
            String value = text(node, field);
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static List<String> textArray(JsonNode node) {
        JsonNode values = node.path("tags");
        if (!values.isArray()) {
            return List.of();
        }
        return StreamSupport.stream(values.spliterator(), false)
                .filter(JsonNode::isString)
                .map(JsonNode::asString)
                .toList();
    }

    public List<SonarIssue> fetchIssues(String sonarUrl, String token, String projectKey) {
        validate(sonarUrl, token, projectKey, remoteOnly, dnsResolver);
        List<SonarIssue> issues = new ArrayList<>();
        int total = -1;
        for (int page = 1; total < 0 || issues.size() < total; page++) {
            JsonNode response = fetchPage(sonarUrl, token, projectKey, page);
            JsonNode pageIssues = response.path("issues");
            if (!pageIssues.isArray()) {
                throw new SonarApiException(HttpStatus.BAD_GATEWAY, "SonarQube returned an unexpected issue-search response.");
            }
            if (total < 0) {
                total = response.path("paging").path("total").asInt(response.path("total").asInt(-1));
                if (total < 0) {
                    throw new SonarApiException(HttpStatus.BAD_GATEWAY, "SonarQube did not include a result total.");
                }
                if (total >= RESULT_LIMIT) {
                    throw new SonarApiException(HttpStatus.UNPROCESSABLE_CONTENT,
                            "SonarQube's 10,000-result API limit was reached. The results may be incomplete, so no export was created. Narrow the project or issue selection and try again.");
                }
            }
            for (JsonNode issue : pageIssues) {
                issues.add(new SonarIssue(
                        text(issue, "key"),
                        firstText(issue),
                        text(issue, "type"),
                        text(issue, "severity"),
                        text(issue, "rule"),
                        text(issue, "component"),
                        issue.path("line").isNumber() ? issue.path("line").intValue() : null,
                        text(issue, "message"),
                        text(issue, "assignee"),
                        text(issue, "effort"),
                        text(issue, "author"),
                        textArray(issue),
                        text(issue, "creationDate"),
                        text(issue, "updateDate")
                ));
            }
            if (pageIssues.isEmpty() && issues.size() < total) {
                throw new SonarApiException(HttpStatus.BAD_GATEWAY, "SonarQube returned fewer issues than its reported total; the result may be incomplete.");
            }
        }
        return List.copyOf(issues);
    }

    public boolean remoteOnly() {
        return remoteOnly;
    }

    private JsonNode fetchPage(String sonarUrl, String token, String projectKey, int page) {
        String baseUrl = sonarUrl.strip();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String requestUrl = baseUrl + "/api/issues/search?components=" + encode(projectKey)
                + "&issueStatuses=OPEN%2CCONFIRMED&ps=" + PAGE_SIZE + "&p=" + page;
        HttpGet request;
        try {
            request = new HttpGet(URI.create(requestUrl));
            request.setHeader("Accept", "application/json");
            request.setHeader("Authorization", "Bearer " + token);
        } catch (IllegalArgumentException e) {
            throw new SonarApiException(HttpStatus.BAD_REQUEST, "Enter a valid SonarQube URL.");
        }

        try {
            return httpClient.execute(request, response -> {
                String body = readBody(response.getEntity());
                if (response.getCode() < 200 || response.getCode() >= 300) {
                    throw apiError(response.getCode(), body);
                }
                return objectMapper.readTree(body);
            });
        } catch (ResponseTooLargeException e) {
            throw new SonarApiException(HttpStatus.BAD_GATEWAY,
                    "SonarQube returned an issue-search response that was too large to process.");
        } catch (IOException e) {
            throw new SonarApiException(HttpStatus.BAD_GATEWAY,
                    "SonarQube is unreachable. Check the URL and confirm the server is running.");
        }
    }

    private static String readBody(HttpEntity entity) throws IOException {
        if (entity == null) {
            return "";
        }
        try (InputStream input = entity.getContent(); var output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                total += count;
                if (total > MAX_RESPONSE_BYTES) {
                    throw new ResponseTooLargeException();
                }
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8);
        }
    }

    private SonarApiException apiError(int statusCode, String body) {
        if (statusCode == 401) {
            return new SonarApiException(HttpStatus.UNAUTHORIZED, "The SonarQube token is invalid or expired.");
        }
        if (statusCode == 403) {
            return new SonarApiException(HttpStatus.FORBIDDEN, "This token does not have permission to view issues for the project.");
        }
        String details = body.toLowerCase(Locale.ROOT);
        if (statusCode == 404 || (statusCode == 400 && (details.contains("not found") || details.contains("does not exist")))) {
            return new SonarApiException(HttpStatus.NOT_FOUND, "The project key was not found in SonarQube.");
        }
        return new SonarApiException(HttpStatus.BAD_GATEWAY, "SonarQube returned an unexpected response (HTTP " + statusCode + ").");
    }

    private static final class AddressResolvingDnsResolver implements DnsResolver {
        private final boolean publicOnly;

        private AddressResolvingDnsResolver(boolean publicOnly) {
            this.publicOnly = publicOnly;
        }

        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses.length == 0) {
                throw new UnknownHostException(host);
            }
            for (InetAddress address : addresses) {
                if (publicOnly && isNonPublicAddress(address)) {
                    throw new UnknownHostException("The hostname resolves to a non-public address.");
                }
            }
            return addresses;
        }

        @Override
        public String resolveCanonicalHostname(String host) throws UnknownHostException {
            resolve(host);
            return host;
        }
    }

    private static boolean isNonPublicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            int third = Byte.toUnsignedInt(bytes[2]);
            return first == 0
                    || first == 100 && second >= 64 && second <= 127
                    || first == 192 && (second == 0 || second == 88 && third == 99)
                    || first == 198 && (second == 18 || second == 19 || second == 51 && third == 100)
                    || first == 203 && second == 0 && third == 113
                    || first >= 224;
        }
        int first = Byte.toUnsignedInt(bytes[0]);
        int second = Byte.toUnsignedInt(bytes[1]);
        int third = Byte.toUnsignedInt(bytes[2]);
        return (first & 0xe0) != 0x20
                || first == 0x20 && second == 0x01 && (third <= 1 || third == 0x0d && bytes[3] == (byte) 0xb8)
                || first == 0x20 && second == 0x02
                || first == 0x3f && second == 0xff && (third & 0xf0) == 0x00;
    }

    private static final class ResponseTooLargeException extends IOException {
    }
}
