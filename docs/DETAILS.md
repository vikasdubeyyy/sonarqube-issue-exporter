# Details

## SonarQube issue export

Enter the SonarQube URL, user token, project key, and project name. In local mode, the URL defaults to `http://localhost:9000` and can reach private or local SonarQube servers on the same network. The app requests `OPEN` and `CONFIRMED` issues in pages of 500, displays totals by severity and type, and offers an `.xlsx` download. The page follows the website's Monsoon Logbook palette, with sage/forest light colors and navy/lime/coral dark colors.

The public hosting mode is enabled with `SONAR_EXPORT_REMOTE_ONLY=true`. It accepts HTTPS URLs only when DNS resolves exclusively to public IP addresses; redirects are disabled, addresses are revalidated when connecting, and each upstream response is limited to 10 MiB. A hosted server cannot access `localhost` or private SonarQube instances. To use those, run the exporter in the same machine or network as SonarQube.

The workbook contains:

- **Project Summary** — project name and key, SonarQube URL, included issue statuses, UTC export time, total issue count, and severity/type tables with counts and shares.
- **Issue Details** — row number, issue key and status, type, severity, rule, component, line, message, assignee, effort, author, tags, and created/updated timestamps. The sheet has severity highlighting, an autofilter, frozen headings, and print scaling. Issues without a line number are retained with a blank Line cell.

SonarQube limits this API to 10,000 results. If the reported total reaches that limit, the app warns that results may be incomplete and refuses to create a potentially truncated workbook.

Downloads are named `sonarqube-<project-name>-issues.xlsx`; surrounding whitespace is trimmed and characters outside letters, numbers, dots, underscores, and hyphens are replaced with underscores.

Tokens are sent in the request body to the app and in the `Authorization: Bearer` header to SonarQube. They are not written to URLs, persisted, or logged. In hosted mode, use a temporary token and only enter it if you trust the hosted service to process it for the export.

## Activity report

The sample activity report remains available:

- `GET /api/reports/activity`
- `GET /api/reports/activity.xlsx`

Both endpoints accept optional inclusive ISO date parameters, for example:

```text
/api/reports/activity?from=2026-12-02&to=2026-12-03
```

A reversed date range returns HTTP 400.

## Project layout

```text
src/main/java/com/vikasdubey/sonarqube/
  SonarQubeIssueExporterApplication.java
  activity/    Activity report API, service, model, and workbook writer
  exporter/    SonarQube API client, web endpoints, summary, and workbook writer
src/main/resources/
  static/      Single-page SonarQube exporter UI
src/test/java/com/vikasdubey/sonarqube/
  activity/    Activity report tests
  exporter/    Mocked SonarQube API and Excel export tests
```
