package com.vikasdubey.sonarqube.exporter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

@Component
public class SonarExcelWriter {
    private static final String REPORT_STATUSES = "OPEN, CONFIRMED";
    private static final String[] ISSUE_COLUMNS = {
        "#", "Issue Key", "Status", "Type", "Severity", "Rule", "Component", "Line",
        "Message", "Assignee", "Effort", "Author", "Tags", "Created At", "Updated At"
    };
    private static final int SUMMARY_TABLE_ROW = 11;

    public byte[] write(
        String sonarUrl,
        String projectKey,
        String projectName,
        List<SonarIssue> issues,
        SonarIssueSummary summary
    ) {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var styles = createStyles(workbook);
            Instant exportedAt = Instant.now();
            createSummarySheet(workbook, styles, sonarUrl, projectKey, projectName, exportedAt, summary);
            createDetailsSheet(workbook, styles, issues);
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not write the SonarQube Excel report.", e);
        }
    }

    private void createSummarySheet(
        XSSFWorkbook workbook,
        Styles styles,
        String sonarUrl,
        String projectKey,
        String projectName,
        Instant exportedAt,
        SonarIssueSummary summary
    ) {
        var sheet = workbook.createSheet("Project Summary");
        sheet.createFreezePane(0, 3);

        var title = sheet.createRow(0);
        title.setHeightInPoints(31);
        writeCell(title, 0, projectName, styles.title());
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 6));

        var subtitle = sheet.createRow(1);
        writeCell(subtitle, 0, "SONARQUBE ISSUE REPORT  /  EXPORTED " + exportedAt, styles.subtitle());
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, 6));

        var reportDetails = sheet.createRow(3);
        writeCell(reportDetails, 0, "REPORT DETAILS", styles.section());
        sheet.addMergedRegion(new CellRangeAddress(3, 3, 0, 6));

        List<Metadata> metadata = List.of(
            new Metadata("Project name", projectName),
            new Metadata("Project key", projectKey),
            new Metadata("SonarQube URL", sonarUrl),
            new Metadata("Issue statuses", REPORT_STATUSES),
            new Metadata("Exported at (UTC)", exportedAt.toString()),
            new Metadata("Total issues", Integer.toString(summary.total()))
        );
        int rowIndex = 4;
        for (Metadata item : metadata) {
            var row = sheet.createRow(rowIndex++);
            writeCell(row, 0, item.label(), styles.metadataLabel());
            writeCell(row, 1, item.value(), styles.body());
            sheet.addMergedRegion(new CellRangeAddress(row.getRowNum(), row.getRowNum(), 1, 6));
        }

        writeCountTable(sheet, SUMMARY_TABLE_ROW, 0, "ISSUES BY SEVERITY", summary.bySeverity(), summary.total(), styles);
        writeCountTable(sheet, SUMMARY_TABLE_ROW, 4, "ISSUES BY TYPE", summary.byType(), summary.total(), styles);

        int[] widths = {25, 16, 13, 3, 27, 16, 13};
        for (int column = 0; column < widths.length; column++) {
            sheet.setColumnWidth(column, widths[column] * 256);
        }
    }

    private void writeCountTable(
        XSSFSheet sheet,
        int startRow,
        int startColumn,
        String title,
        Map<String, Long> counts,
        int total,
        Styles styles
    ) {
        var titleRow = sheet.getRow(startRow);
        if (titleRow == null) {
            titleRow = sheet.createRow(startRow);
        }
        writeCell(titleRow, startColumn, title, styles.section());
        sheet.addMergedRegion(new CellRangeAddress(startRow, startRow, startColumn, startColumn + 2));

        var header = rowAt(sheet, startRow + 1);
        writeCell(header, startColumn, "Category", styles.tableHeader());
        writeCell(header, startColumn + 1, "Issues", styles.tableHeader());
        writeCell(header, startColumn + 2, "Share", styles.tableHeader());

        int rowIndex = startRow + 2;
        long categoryTotal = 0;
        for (var entry : new TreeMap<>(counts).entrySet()) {
            var row = rowAt(sheet, rowIndex++);
            writeCell(row, startColumn, entry.getKey(), styles.body());
            writeNumber(row, startColumn + 1, entry.getValue(), styles.body());
            writeNumber(row, startColumn + 2, total == 0 ? 0 : (double) entry.getValue() / total, styles.percentage());
            categoryTotal += entry.getValue();
        }

        var totalRow = rowAt(sheet, rowIndex);
        writeCell(totalRow, startColumn, "Total", styles.total());
        writeNumber(totalRow, startColumn + 1, categoryTotal, styles.total());
        writeNumber(totalRow, startColumn + 2, total == 0 ? 0 : 1, styles.totalPercentage());
    }

    private void createDetailsSheet(XSSFWorkbook workbook, Styles styles, List<SonarIssue> issues) {
        var sheet = workbook.createSheet("Issue Details");
        var header = sheet.createRow(0);
        header.setHeightInPoints(34);
        for (int column = 0; column < ISSUE_COLUMNS.length; column++) {
            writeCell(header, column, ISSUE_COLUMNS[column], styles.tableHeader());
        }

        int rowIndex = 1;
        for (SonarIssue issue : issues) {
            var row = sheet.createRow(rowIndex);
            CellStyle bodyStyle = rowIndex % 2 == 0 ? styles.bodyAlternate() : styles.body();
            CellStyle centeredStyle = rowIndex % 2 == 0 ? styles.bodyAlternateCentered() : styles.bodyCentered();
            CellStyle severityStyle = styles.severity().get(issue.severity().toUpperCase());
            if (severityStyle == null) {
                severityStyle = bodyStyle;
            }

            writeNumber(row, 0, rowIndex, centeredStyle);
            writeCell(row, 1, issue.key(), bodyStyle);
            writeCell(row, 2, issue.status(), bodyStyle);
            writeCell(row, 3, issue.type(), bodyStyle);
            writeCell(row, 4, issue.severity(), severityStyle);
            writeCell(row, 5, issue.rule(), bodyStyle);
            writeCell(row, 6, issue.component(), bodyStyle);
            if (issue.line() != null) {
                writeNumber(row, 7, issue.line(), centeredStyle);
            } else {
                var lineCell = row.createCell(7, CellType.BLANK);
                lineCell.setCellStyle(centeredStyle);
            }
            writeCell(row, 8, issue.message(), bodyStyle);
            writeCell(row, 9, issue.assignee(), bodyStyle);
            writeCell(row, 10, issue.effort(), bodyStyle);
            writeCell(row, 11, issue.author(), bodyStyle);
            writeCell(row, 12, String.join(", ", issue.tags()), bodyStyle);
            writeCell(row, 13, issue.creationDate(), bodyStyle);
            writeCell(row, 14, issue.updateDate(), bodyStyle);
            row.setHeightInPoints(Math.min(96, 18 * Math.max(1, (issue.message().length() + 79) / 80)));
            rowIndex++;
        }

        sheet.setAutoFilter(new CellRangeAddress(0, Math.max(0, rowIndex - 1), 0, ISSUE_COLUMNS.length - 1));
        sheet.createFreezePane(0, 1);
        sheet.setFitToPage(true);
        sheet.getPrintSetup().setLandscape(true);
        sheet.getPrintSetup().setFitWidth((short) 1);
        sheet.getPrintSetup().setFitHeight((short) 0);

        int[] widths = {7, 25, 15, 20, 17, 30, 48, 9, 72, 24, 13, 24, 32, 25, 25};
        for (int column = 0; column < widths.length; column++) {
            sheet.setColumnWidth(column, widths[column] * 256);
        }
    }

    private static Styles createStyles(XSSFWorkbook workbook) {
        var title = style(workbook, "#1a2a20", true, true, HorizontalAlignment.LEFT);
        title.getFont().setFontHeightInPoints((short) 17);
        var subtitle = style(workbook, "#2f6b3f", true, true, HorizontalAlignment.LEFT);
        var section = style(workbook, "#b4532a", true, true, HorizontalAlignment.LEFT);
        var tableHeader = style(workbook, "#2f6b3f", true, true, HorizontalAlignment.CENTER);
        var metadataLabel = style(workbook, "#dce2cf", true, false, HorizontalAlignment.LEFT);
        var body = style(workbook, "#ffffff", false, false, HorizontalAlignment.LEFT);
        var bodyAlternate = style(workbook, "#f2f5ea", false, false, HorizontalAlignment.LEFT);
        var bodyCentered = style(workbook, "#ffffff", false, false, HorizontalAlignment.CENTER);
        var bodyAlternateCentered = style(workbook, "#f2f5ea", false, false, HorizontalAlignment.CENTER);
        var total = style(workbook, "#e8ecdf", true, false, HorizontalAlignment.LEFT);
        var percentage = style(workbook, "#ffffff", false, false, HorizontalAlignment.RIGHT);
        percentage.setDataFormat(workbook.createDataFormat().getFormat("0.0%"));
        var totalPercentage = style(workbook, "#e8ecdf", true, false, HorizontalAlignment.RIGHT);
        totalPercentage.setDataFormat(workbook.createDataFormat().getFormat("0.0%"));

        var severity = Map.of(
            "BLOCKER", style(workbook, "#8a2731", true, true, HorizontalAlignment.CENTER),
            "CRITICAL", style(workbook, "#8a2731", true, true, HorizontalAlignment.CENTER),
            "MAJOR", style(workbook, "#b4532a", true, true, HorizontalAlignment.CENTER),
            "MINOR", style(workbook, "#ecbe34", true, false, HorizontalAlignment.CENTER),
            "INFO", style(workbook, "#2f6b3f", true, true, HorizontalAlignment.CENTER)
        );
        return new Styles(title, subtitle, section, tableHeader, metadataLabel, body, bodyAlternate, bodyCentered,
            bodyAlternateCentered, total, percentage, totalPercentage, severity);
    }

    private static XSSFCellStyle style(
        XSSFWorkbook workbook,
        String fill,
        boolean bold,
        boolean whiteText,
        HorizontalAlignment alignment
    ) {
        var style = workbook.createCellStyle();
        style.setFillForegroundColor(color(fill));
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setAlignment(alignment);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setBottomBorderColor(color("#bfc9b2"));
        style.setTopBorderColor(color("#bfc9b2"));
        style.setLeftBorderColor(color("#bfc9b2"));
        style.setRightBorderColor(color("#bfc9b2"));
        Font font = workbook.createFont();
        font.setBold(bold);
        if (whiteText) {
            font.setColor(IndexedColors.WHITE.getIndex());
        }
        style.setFont(font);
        return style;
    }

    private static XSSFColor color(String hex) {
        int red = Integer.parseInt(hex.substring(1, 3), 16);
        int green = Integer.parseInt(hex.substring(3, 5), 16);
        int blue = Integer.parseInt(hex.substring(5, 7), 16);
        return new XSSFColor(new byte[]{(byte) red, (byte) green, (byte) blue}, null);
    }

    private static void writeCell(Row row, int column, String value, CellStyle style) {
        var cell = row.createCell(column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private static Row rowAt(XSSFSheet sheet, int rowIndex) {
        var row = sheet.getRow(rowIndex);
        return row == null ? sheet.createRow(rowIndex) : row;
    }

    private static void writeNumber(Row row, int column, double value, CellStyle style) {
        var cell = row.createCell(column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    private record Metadata(String label, String value) {}

    private record Styles(
        XSSFCellStyle title,
        XSSFCellStyle subtitle,
        XSSFCellStyle section,
        XSSFCellStyle tableHeader,
        XSSFCellStyle metadataLabel,
        XSSFCellStyle body,
        XSSFCellStyle bodyAlternate,
        XSSFCellStyle bodyCentered,
        XSSFCellStyle bodyAlternateCentered,
        XSSFCellStyle total,
        XSSFCellStyle percentage,
        XSSFCellStyle totalPercentage,
        Map<String, XSSFCellStyle> severity
    ) {}
}
