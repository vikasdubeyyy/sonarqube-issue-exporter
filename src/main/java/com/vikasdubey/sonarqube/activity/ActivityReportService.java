package com.vikasdubey.sonarqube.activity;

import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
public class ActivityReportService {
    // Deterministic sample data keeps the application usable without an external service.
    private static final List<ActivityRow> SAMPLE = List.of(
            new ActivityRow("A-101", "Orders", "Standard orders", LocalDate.of(2026, 12, 1), 24),
            new ActivityRow("A-102", "Returns", "Returned items", LocalDate.of(2026, 12, 2), 3),
            new ActivityRow("A-103", "Orders", "Express orders", LocalDate.of(2026, 12, 3), 12),
            new ActivityRow("A-104", "Inventory", "Stock receipts", LocalDate.of(2026, 12, 5), 40)
    );

    public List<ActivityRow> find(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("from must be on or before to");
        }
        return SAMPLE.stream()
                .filter(row -> from == null || !row.date().isBefore(from))
                .filter(row -> to == null || !row.date().isAfter(to))
                .toList();
    }
}
