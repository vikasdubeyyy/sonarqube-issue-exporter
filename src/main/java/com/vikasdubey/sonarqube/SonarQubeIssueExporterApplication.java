package com.vikasdubey.sonarqube;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class SonarQubeIssueExporterApplication {
    static void main(String[] args) {
        SpringApplication.run(SonarQubeIssueExporterApplication.class, args);
    }
}
