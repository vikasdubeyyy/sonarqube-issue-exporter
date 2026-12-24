package com.vikasdubey.sonarqube.activity;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ActivityReportTest {
    private final ActivityReportService service = new ActivityReportService();
    private final ExcelReportWriter writer = new ExcelReportWriter();

    @Test
    void dateRangeIsInclusive() {
        var rows = service.find(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 3));
        assertEquals(2, rows.size());
        assertEquals("A-102", rows.getFirst().id());
        assertEquals("A-103", rows.getLast().id());
    }

    @Test
    void rejectsReversedRange() {
        assertThrows(IllegalArgumentException.class,
                () -> service.find(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 2)));
    }

    @Test
    void workbookContainsTypedRows() throws Exception {
        byte[] bytes = writer.write(service.find(null, null));
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var sheet = workbook.getSheet("Activity");
            assertEquals("ID", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("A-101", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals(24.0, sheet.getRow(1).getCell(4).getNumericCellValue());
            assertEquals(4, sheet.getLastRowNum());
        }
    }

    @Test
    void endpointsReturnDownloadAndRejectInvalidRange() throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new ActivityReportController(service, writer)).build();
        mvc.perform(get("/api/reports/activity.xlsx"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=activity-report.xlsx"));
        mvc.perform(get("/api/reports/activity").param("from", "2026-12-03").param("to", "2026-12-02"))
                .andExpect(status().isBadRequest());
    }
}
