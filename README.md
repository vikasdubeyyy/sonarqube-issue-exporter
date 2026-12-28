# SonarQube Issue Exporter

Turn a SonarQube project's open issues into an Excel file, with totals by severity and type.

**Try it:** https://sonarqube.vikasdubey.com. It works with SonarQube servers that are reachable
over public HTTPS. Use a temporary token, and only if you trust a hosted service with it.

For a private or local server, run it yourself.

![SonarQube Issue Exporter: the form for connecting a project, beside an empty issue overview](docs/screenshot.png)

## What it does

- Exports a project's open issues to an Excel file, with totals by severity and type.
- The token is not saved or logged.
- Only issues with status `OPEN` or `CONFIRMED` are exported.
- SonarQube returns at most 10,000 results. At that limit the app refuses to build a partial file.

See [the details](docs/DETAILS.md) for what is in the workbook and how hosted mode protects requests.

## Run it

You need JDK 25, Maven 3.9 or later, and a SonarQube token that can view the project's issues.

```
git clone https://github.com/vikasdubeyyy/sonarqube-issue-exporter
cd sonarqube-issue-exporter
mvn spring-boot:run
```

Open http://127.0.0.1:8080, then enter the SonarQube URL, your token, the project key and its name.

## Tests

```
mvn test
```

## Credits

Thanks to [ThinkingStudio](https://github.com/ThinkingStudio) for the reference project.

## License

MIT, see [`LICENSE`](LICENSE).
