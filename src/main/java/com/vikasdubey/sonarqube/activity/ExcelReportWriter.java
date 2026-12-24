package com.vikasdubey.sonarqube.activity;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

@Component
public class ExcelReportWriter {
    public byte[] write(List<ActivityRow> rows) {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Activity");
            var header = sheet.createRow(0);
            var headings = List.of("ID", "Category", "Description", "Date", "Quantity");
            for (int i = 0; i < headings.size(); i++) {
                header.createCell(i).setCellValue(headings.get(i));
            }
            int index = 1;
            for (var entry : rows) {
                var row = sheet.createRow(index++);
                row.createCell(0).setCellValue(entry.id());
                row.createCell(1).setCellValue(entry.category());
                row.createCell(2).setCellValue(entry.description());
                row.createCell(3).setCellValue(entry.date().toString());
                row.createCell(4).setCellValue(entry.quantity());
            }
            sheet.createFreezePane(0, 1);
            sheet.setColumnWidth(0, 14 * 256);
            sheet.setColumnWidth(1, 18 * 256);
            sheet.setColumnWidth(2, 32 * 256);
            sheet.setColumnWidth(3, 14 * 256);
            sheet.setColumnWidth(4, 12 * 256);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write the Excel report", e);
        }
    }
}
