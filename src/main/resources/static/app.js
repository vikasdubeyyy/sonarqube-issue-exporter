const form = document.querySelector("#export-form");
const state = document.querySelector("#state");
const summary = document.querySelector("#summary");
const totalPill = document.querySelector("#total-pill");
const totalValue = document.querySelector("#total-value");
const alertBox = document.querySelector("#alert");
const analyzeButton = document.querySelector("#analyze");
const downloadButton = document.querySelector("#download");
const downloadStatus = document.querySelector("#download-status");
const themeToggle = document.querySelector("#theme-toggle");
const themeIcon = document.querySelector("#theme-icon");
const themeMeta = document.querySelector('meta[name="theme-color"]');
const serviceMode = document.querySelector("#service-mode");
const serviceFooter = document.querySelector("#service-footer");
const appVersion = document.querySelector("#app-version");
const sonarUrl = document.querySelector("#sonar-url");
const sonarUrlHint = document.querySelector("#sonar-url-hint");
let currentRequest = null;
let analysisRun = 0;

async function configureServiceMode() {
    try {
        const response = await fetch("/api/sonar/config", {cache: "no-store"});
        if (!response.ok) {
            throw new Error("Could not load service settings.");
        }
        const config = await response.json();
        appVersion.textContent = `v${config.version}`;
        if (config.remoteOnly) {
            sonarUrl.value = "";
            serviceMode.textContent = "Public service · HTTPS";
            serviceFooter.textContent = "Public SonarQube servers · HTTPS required";
            sonarUrlHint.textContent = "Use an internet-reachable HTTPS server. For private or local SonarQube, run the exporter in that network.";
        } else {
            sonarUrl.value = "http://localhost:9000";
            serviceMode.textContent = "Local · private";
            serviceFooter.textContent = "Local report generation";
            sonarUrlHint.textContent = "The exporter connects from this machine, so local and private SonarQube servers are supported.";
        }
    } catch {
        serviceMode.textContent = "Service settings unavailable";
        sonarUrlHint.textContent = "Could not load connection requirements. Reload this page before continuing.";
        document.querySelector("#analyze").disabled = true;
    }
}

configureServiceMode();

function chooseTheme() {
    try {
        const savedTheme = localStorage.getItem("sonarqube-export-theme");
        if (savedTheme === "light" || savedTheme === "dark") {
            return savedTheme;
        }
    } catch {
        // Theme switching remains available when storage is disabled.
    }
    return window.matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light";
}

function applyTheme(theme) {
    document.documentElement.dataset.theme = theme;
    themeMeta.content = theme === "dark" ? "#0a0e27" : "#e8ecdf";
    themeToggle.setAttribute("aria-label", `Switch to ${theme === "dark" ? "light" : "dark"} theme`);
    themeToggle.title = `Switch to ${theme === "dark" ? "light" : "dark"} theme`;
    themeIcon.innerHTML = theme === "dark"
        ? '<path d="M12 3v2m0 14v2M3 12h2m14 0h2M5.64 5.64l1.42 1.42m9.88 9.88 1.42 1.42m0-12.72-1.42 1.42m-9.88 9.88-1.42 1.42"/><circle cx="12" cy="12" r="4"/>'
        : '<path d="M20.2 15.1A8.4 8.4 0 0 1 8.9 3.8 8.5 8.5 0 1 0 20.2 15.1Z"/>';
}

applyTheme(chooseTheme());
themeToggle.addEventListener("click", () => {
    const theme = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
    try {
        localStorage.setItem("sonarqube-export-theme", theme);
    } catch {
        // The selected theme still applies for this page session.
    }
    applyTheme(theme);
});

function renderState(title, message, loading = false) {
    state.replaceChildren();
    const inner = document.createElement("div");
    inner.className = "state-inner";

    if (loading) {
        const spinner = document.createElement("div");
        spinner.className = "spinner";
        spinner.setAttribute("aria-hidden", "true");
        inner.append(spinner);
    } else {
        const symbol = document.createElement("div");
        symbol.className = "state-symbol";
        symbol.setAttribute("aria-hidden", "true");
        const svg = document.createElementNS("http://www.w3.org/2000/svg", "svg");
        svg.setAttribute("viewBox", "0 0 24 24");
        svg.setAttribute("fill", "none");
        svg.setAttribute("stroke", "currentColor");
        svg.setAttribute("stroke-width", "1.8");
        svg.setAttribute("stroke-linecap", "round");
        svg.setAttribute("stroke-linejoin", "round");
        const shape = document.createElementNS("http://www.w3.org/2000/svg", "path");
        if (title === "No open issues found") {
            shape.setAttribute("d", "m5 12 4 4L19 6");
        } else if (title === "Could not load this project") {
            shape.setAttribute("d", "M12 8v5m0 4h.01");
            const circle = document.createElementNS("http://www.w3.org/2000/svg", "circle");
            circle.setAttribute("cx", "12");
            circle.setAttribute("cy", "12");
            circle.setAttribute("r", "9");
            svg.append(circle);
        } else {
            shape.setAttribute("d", "M8 12h8m-4-4v8");
            const circle = document.createElementNS("http://www.w3.org/2000/svg", "circle");
            circle.setAttribute("cx", "12");
            circle.setAttribute("cy", "12");
            circle.setAttribute("r", "9");
            svg.append(circle);
        }
        svg.append(shape);
        symbol.append(svg);
        inner.append(symbol);
    }

    const heading = document.createElement("strong");
    heading.textContent = title;
    const description = document.createElement("p");
    description.textContent = message;
    inner.append(heading, description);
    state.append(inner);
    state.hidden = false;
}

function categoryOrder(left, right) {
    const order = ["BLOCKER", "CRITICAL", "MAJOR", "MINOR", "INFO", "BUG", "VULNERABILITY", "CODE_SMELL", "SECURITY_HOTSPOT"];
    const leftIndex = order.indexOf(left);
    const rightIndex = order.indexOf(right);
    if (leftIndex >= 0 || rightIndex >= 0) {
        return (leftIndex < 0 ? order.length : leftIndex) - (rightIndex < 0 ? order.length : rightIndex);
    }
    return left.localeCompare(right);
}

function labelFor(value) {
    return value.toLowerCase().replaceAll("_", " ").replace(/\b\w/g, letter => letter.toUpperCase());
}

function renderCounts(container, entries) {
    container.replaceChildren();
    const values = Object.entries(entries || {}).sort(([left], [right]) => categoryOrder(left, right));
    const max = Math.max(1, ...values.map(([, count]) => count));
    for (const [label, count] of values) {
        const row = document.createElement("div");
        row.className = `count-row tone-${label.toLowerCase().replace(/[^a-z0-9-]/g, "-")}`;

        const name = document.createElement("span");
        name.className = "count-label";
        name.textContent = labelFor(label);

        const track = document.createElement("span");
        track.className = "bar-track";
        track.setAttribute("aria-hidden", "true");
        const fill = document.createElement("span");
        fill.className = "bar-fill";
        fill.style.width = `${Math.max(3, (count / max) * 100)}%`;
        track.append(fill);

        const value = document.createElement("span");
        value.className = "count-value";
        value.textContent = count.toLocaleString();
        row.append(name, track, value);
        container.append(row);
    }

    const total = Object.values(entries || {}).reduce((sum, count) => sum + count, 0);
    const totalRow = document.createElement("div");
    totalRow.className = "count-row total-row";
    const totalLabel = document.createElement("span");
    totalLabel.textContent = "Total";
    const spacer = document.createElement("span");
    spacer.className = "bar-track";
    spacer.setAttribute("aria-hidden", "true");
    const totalCount = document.createElement("span");
    totalCount.className = "count-value";
    totalCount.textContent = total.toLocaleString();
    totalRow.append(totalLabel, spacer, totalCount);
    container.append(totalRow);
}

function clearSummary() {
    analysisRun++;
    currentRequest = null;
    analyzeButton.disabled = false;
    state.removeAttribute("aria-busy");
    state.hidden = false;
    summary.hidden = true;
    totalPill.hidden = true;
    alertBox.hidden = true;
    downloadStatus.textContent = "";
    renderState("Ready for a project", "Enter your SonarQube connection and project details to view the issue breakdown.");
}

form.addEventListener("input", () => {
    if (currentRequest || !alertBox.hidden) {
        clearSummary();
    }
});

async function responseError(response) {
    try {
        const body = await response.json();
        return body.error || `Request failed with status ${response.status}.`;
    } catch {
        return `Request failed with status ${response.status}.`;
    }
}

form.addEventListener("submit", async event => {
    event.preventDefault();
    const run = ++analysisRun;
    const request = Object.fromEntries(new FormData(form).entries());
    currentRequest = request;
    alertBox.hidden = true;
    downloadStatus.textContent = "";
    totalPill.hidden = true;
    summary.hidden = true;
    state.hidden = false;
    state.setAttribute("aria-busy", "true");
    analyzeButton.disabled = true;
    renderState("Connecting to SonarQube", "Fetching every issue page for this project. This can take a moment.", true);

    try {
        const response = await fetch("/api/sonar/summary", {
            method: "POST",
            headers: {"Content-Type": "application/json"},
            body: JSON.stringify(request)
        });
        if (!response.ok) {
            throw new Error(await responseError(response));
        }

        const data = await response.json();
        if (run !== analysisRun) {
            return;
        }
        renderCounts(document.querySelector("#severity-counts"), data.bySeverity);
        renderCounts(document.querySelector("#type-counts"), data.byType);
        totalValue.textContent = data.total.toLocaleString();
        totalPill.hidden = false;
        document.querySelector("#project-context").textContent =
            `${currentRequest.projectName} · ${currentRequest.projectKey} · OPEN + CONFIRMED`;
        document.querySelector("#summary-note").textContent = data.total === 0
            ? "An empty workbook with project details and zero totals is ready to download."
            : "The workbook includes every returned issue, including issues without a line number.";
        state.hidden = data.total !== 0;
        summary.hidden = false;
        if (data.total === 0) {
            renderState("No open issues found", "This project has no open or confirmed issues in the current analysis.");
        }
    } catch (error) {
        if (run !== analysisRun) {
            return;
        }
        currentRequest = null;
        renderState("Could not load this project", "Check the connection and project details, then try again.");
        alertBox.textContent = error.message || "An unexpected error occurred.";
        alertBox.hidden = false;
    } finally {
        if (run === analysisRun) {
            state.removeAttribute("aria-busy");
            analyzeButton.disabled = false;
        }
    }
});

downloadButton.addEventListener("click", async () => {
    if (!currentRequest) {
        return;
    }
    const request = currentRequest;
    downloadButton.disabled = true;
    downloadButton.setAttribute("aria-busy", "true");
    downloadButton.querySelector("span").textContent = "Preparing workbook";
    alertBox.hidden = true;
    downloadStatus.textContent = "";

    try {
        const response = await fetch("/api/sonar/export", {
            method: "POST",
            headers: {"Content-Type": "application/json"},
            body: JSON.stringify(request)
        });
        if (!response.ok) {
            throw new Error(await responseError(response));
        }

        const file = await response.blob();
        const objectUrl = URL.createObjectURL(file);
        const link = document.createElement("a");
        link.href = objectUrl;
        const safeProjectName = request.projectName.trim().replace(/[^A-Za-z0-9._-]/g, "_");
        link.download = `sonarqube-${safeProjectName}-issues.xlsx`;
        link.click();
        window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1000);
        downloadStatus.textContent = "Workbook downloaded.";
    } catch (error) {
        alertBox.textContent = error.message || "The Excel report could not be created.";
        alertBox.hidden = false;
    } finally {
        downloadButton.disabled = false;
        downloadButton.removeAttribute("aria-busy");
        downloadButton.querySelector("span").textContent = "Download Excel workbook";
    }
});
