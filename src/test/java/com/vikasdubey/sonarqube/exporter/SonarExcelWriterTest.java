package com.vikasdubey.sonarqube.exporter;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SonarExcelWriterTest {
    @Test
    void createsDownloadableWorkbookWhenNoIssuesAreFound() throws Exception {
        var summary = new SonarIssueSummary(0, Map.of(), Map.of());
        var bytes = new SonarExcelWriter().write("http://localhost:9000", "empty-key", "Empty project", List.of(), summary);

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var project = workbook.getSheet("Project Summary");
            var details = workbook.getSheet("Issue Details");
            assertEquals("empty-key", project.getRow(5).getCell(1).getStringCellValue());
            assertEquals("0", project.getRow(9).getCell(1).getStringCellValue());
            assertEquals(0.0, project.getRow(13).getCell(1).getNumericCellValue());
            assertEquals(0.0, project.getRow(13).getCell(5).getNumericCellValue());
            assertEquals(0, details.getLastRowNum());
            assertEquals("A1:O1", details.getCTWorksheet().getAutoFilter().getRef());
        }
    }

    @Test
    void exportsSummaryAndKeepsIssuesWithoutLineNumbers() throws Exception {
        var issues = List.of(
                new SonarIssue("AX-1", "OPEN", "BUG", "MAJOR", "java:S1", "app:src/A.java", 12,
                        "Has a line", "developer", "5min", "scanner", List.of("bug"),
                        "2026-12-01T10:00:00+0000", "2026-12-02T10:00:00+0000"),
                new SonarIssue("AX-2", "CONFIRMED", "CODE_SMELL", "MINOR", "java:S2", "app:src/B.java", null,
                        "No line", "", "10min", "scanner", List.of("maintainability"),
                        "2026-12-01T11:00:00+0000", "2026-12-02T11:00:00+0000")
        );
        var summary = new SonarIssueSummary(2, Map.of("MAJOR", 1L, "MINOR", 1L), Map.of("BUG", 1L, "CODE_SMELL", 1L));
        var bytes = new SonarExcelWriter().write("http://localhost:9000", "sample-key", "Sample project", issues, summary);

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var project = workbook.getSheet("Project Summary");
            var details = workbook.getSheet("Issue Details");
            assertEquals("Sample project", project.getRow(0).getCell(0).getStringCellValue());
            assertEquals("sample-key", project.getRow(5).getCell(1).getStringCellValue());
            assertTrue(project.getRow(8).getCell(1).getStringCellValue().length() > 0);
            assertEquals("#", details.getRow(0).getCell(0).getStringCellValue());
            assertEquals("AX-2", details.getRow(2).getCell(1).getStringCellValue());
            assertEquals("CONFIRMED", details.getRow(2).getCell(2).getStringCellValue());
            assertEquals("No line", details.getRow(2).getCell(8).getStringCellValue());
            assertEquals("maintainability", details.getRow(2).getCell(12).getStringCellValue());
            assertEquals(CellType.BLANK, details.getRow(2).getCell(7).getCellType());
            assertEquals("A1:O3", details.getCTWorksheet().getAutoFilter().getRef());
            assertEquals(1, details.getPaneInformation().getHorizontalSplitPosition());
        }
    }
}
