package com.vikasdubey.sonarqube.activity;

import java.time.LocalDate;

public record ActivityRow(String id, String category, String description, LocalDate date, int quantity) {
}
