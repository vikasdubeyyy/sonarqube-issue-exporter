package com.vikasdubey.sonarqube.exporter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SonarExportControllerTest {
    @Test
    void exposesModeHealthAndVersionWithoutSonarCredentials() {
        var client = mock(SonarIssueClient.class);
        when(client.remoteOnly()).thenReturn(true);
        var controller = new SonarExportController(client, mock(SonarExcelWriter.class), "1.2.3-SNAPSHOT");

        assertEquals(true, controller.config().get("remoteOnly"));
        assertEquals("1.2.3", controller.config().get("version"));
        assertEquals("UP", controller.health().get("status"));
        assertEquals("1.2.3", controller.version().get("version"));
    }

    @Test
    void trimsProjectNameWhenCreatingDownloadFilename() {
        var client = mock(SonarIssueClient.class);
        var excel = mock(SonarExcelWriter.class);
        when(client.fetchIssues("http://localhost:9000", "test-token", "ConfigWatcher")).thenReturn(List.of());
        var controller = new SonarExportController(client, excel);

        var response = controller.export(new SonarExportRequest(
                "http://localhost:9000",
                "test-token",
                "ConfigWatcher",
                " ConfigWatcher "
        ));

        assertEquals(
                "attachment; filename=\"sonarqube-ConfigWatcher-issues.xlsx\"",
                response.getHeaders().getFirst("Content-Disposition")
        );
    }
}
