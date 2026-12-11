(() => {
    "use strict";

    const state = {
        aiConfigured: false,
        currentComparison: null,
        pollTimer: null,
        wasIngestionRunning: false
    };

    const dom = {
        modeIndicator: document.getElementById("mode-indicator"),
        windowDays: document.getElementById("window-days"),
        globalAlert: document.getElementById("global-alert"),
        btnIngest: document.getElementById("btn-ingest"),
        btnIndex: document.getElementById("btn-index"),
        btnRefresh: document.getElementById("btn-refresh"),
        pipelineFeedback: document.getElementById("pipeline-feedback"),
        statTotal: document.getElementById("stat-total"),
        statIndexed: document.getElementById("stat-indexed"),
        statPending: document.getElementById("stat-pending"),
        statFailed: document.getElementById("stat-failed"),
        statCoverage: document.getElementById("stat-coverage"),
        statIngestionStatus: document.getElementById("stat-ingestion-status"),
        statIngestionTime: document.getElementById("stat-ingestion-time"),
        btnGenerate: document.getElementById("btn-generate"),
        btnDemo: document.getElementById("btn-demo"),
        btnDownload: document.getElementById("btn-download"),
        reportLoading: document.getElementById("report-loading"),
        reportLoadingText: document.getElementById("report-loading-text"),
        reportError: document.getElementById("report-error"),
        demoBanner: document.getElementById("demo-banner"),
        reportMeta: document.getElementById("report-meta"),
        metaCommunity: document.getElementById("meta-community"),
        metaPeriod: document.getElementById("meta-period"),
        metaGenerated: document.getElementById("meta-generated"),
        metaModel: document.getElementById("meta-model"),
        reportsEmpty: document.getElementById("reports-empty"),
        reportsGrid: document.getElementById("reports-grid"),
        baselineCard: document.getElementById("baseline-card"),
        ragCard: document.getElementById("rag-card"),
        comparisonSection: document.getElementById("comparison-section"),
        metricsTbody: document.getElementById("metrics-tbody"),
        evaluationCriteria: document.getElementById("evaluation-criteria"),
        observationsList: document.getElementById("observations-list"),
        topRetrievedEmpty: document.getElementById("top-retrieved-empty"),
        topRetrievedList: document.getElementById("top-retrieved-list"),
        searchForm: document.getElementById("search-form"),
        searchInput: document.getElementById("search-input"),
        btnSearch: document.getElementById("btn-search"),
        searchError: document.getElementById("search-error"),
        searchEmpty: document.getElementById("search-empty"),
        searchResults: document.getElementById("search-results")
    };

    function el(tag, className, text) {
        const node = document.createElement(tag);
        if (className) node.className = className;
        if (text !== undefined && text !== null) node.textContent = String(text);
        return node;
    }

    function clear(node) {
        while (node.firstChild) node.removeChild(node.firstChild);
    }

    /** Validates external links to allow only http: and https: protocols. */
    function safeHttpUrl(rawUrl) {
        if (!rawUrl || typeof rawUrl !== "string") return null;
        try {
            const parsed = new URL(rawUrl.trim());
            if (parsed.protocol === "https:" || parsed.protocol === "http:") {
                return parsed.href;
            }
        } catch (_) {
            return null;
        }
        return null;
    }

    function formatIso(iso) {
        if (!iso) return "N/A";
        const date = new Date(iso);
        return Number.isNaN(date.getTime()) ? String(iso) : date.toISOString().replace("T", " ").slice(0, 19) + " UTC";
    }

    function formatMetric(value, suffix = "") {
        return value === null || value === undefined ? "N/A" : `${value}${suffix}`;
    }

    async function apiRequest(url, options = {}) {
        const response = await fetch(url, {
            headers: { "Accept": "application/json", ...(options.headers || {}) },
            ...options
        });
        if (response.status === 404) {
            return { notFound: true, status: 404, data: null };
        }
        const text = await response.text();
        let data = null;
        if (text) {
            try {
                data = JSON.parse(text);
            } catch (_) {
                data = null;
            }
        }
        if (!response.ok) {
            const detail = (data && (data.detail || data.message || data.title))
                || `Request failed with HTTP ${response.status}`;
            const err = new Error(detail);
            err.status = response.status;
            throw err;
        }
        return { notFound: false, status: response.status, data };
    }

    function showAlert(node, message) {
        if (!message) {
            node.classList.add("hidden");
            node.textContent = "";
            return;
        }
        node.textContent = message;
        node.classList.remove("hidden");
    }

    function updateModeIndicator() {
        const viewingDemo = state.currentComparison && state.currentComparison.demoMode;
        if (viewingDemo) {
            dom.modeIndicator.textContent = state.aiConfigured ? "Demo Report (Live Key Available)" : "Demo Mode (No API Key)";
            dom.modeIndicator.className = "pill pill-demo";
        } else if (state.aiConfigured) {
            dom.modeIndicator.textContent = "Live Mode";
            dom.modeIndicator.className = "pill pill-live";
        } else {
            dom.modeIndicator.textContent = "Demo Mode (No API Key)";
            dom.modeIndicator.className = "pill pill-demo";
        }
    }

    async function refreshPipelineStatus() {
        try {
            const [idxRes, ingRes] = await Promise.all([
                apiRequest("/api/indexing/status"),
                apiRequest("/api/ingestion/runs/latest")
            ]);

            if (idxRes.data) {
                const s = idxRes.data;
                state.aiConfigured = Boolean(s.aiConfigured);
                dom.statTotal.textContent = String(s.totalDocuments ?? 0);
                dom.statIndexed.textContent = String(s.indexedDocuments ?? 0);
                dom.statPending.textContent = String(s.pendingDocuments ?? 0);
                dom.statFailed.textContent = String(s.failedDocuments ?? 0);
                dom.statCoverage.textContent = s.totalDocuments > 0 ? `${s.coveragePercent}%` : "0%";
                updateModeIndicator();
            }

            if (ingRes.notFound || !ingRes.data) {
                dom.statIngestionStatus.textContent = "Not run yet";
                dom.statIngestionTime.textContent = "—";
                stopPolling();
            } else {
                const run = ingRes.data;
                const failSuffix = run.failedFetches > 0 ? `, ${run.failedFetches} comment fetch failed` : "";
                dom.statIngestionStatus.textContent = `${run.status} (+${run.stored} new, ${run.duplicates} dup${failSuffix})`;
                dom.statIngestionTime.textContent = formatIso(run.finishedAt || run.startedAt);
                if (run.status === "RUNNING") {
                    state.wasIngestionRunning = true;
                    showAlert(dom.pipelineFeedback, "Ingestion is currently running in the background…");
                    dom.btnIngest.disabled = true;
                    startPolling();
                } else {
                    dom.btnIngest.disabled = false;
                    stopPolling();
                    if (run.status === "FAILED" && run.error) {
                        showAlert(dom.pipelineFeedback, `Last ingestion failed: ${run.error}`);
                    } else if (run.status === "PARTIAL") {
                        showAlert(dom.pipelineFeedback,
                                `Last ingestion completed partially: ${run.failedFetches} story comment fetch(es) failed.`);
                    } else if (state.wasIngestionRunning) {
                        showAlert(dom.pipelineFeedback, "");
                    }
                    state.wasIngestionRunning = false;
                }
            }
            showAlert(dom.globalAlert, "");
        } catch (err) {
            showAlert(dom.globalAlert, `Unable to reach backend status endpoints: ${err.message}`);
        }
    }

    function startPolling() {
        if (state.pollTimer) return;
        state.pollTimer = window.setInterval(refreshPipelineStatus, 3000);
    }

    function stopPolling() {
        if (!state.pollTimer) return;
        window.clearInterval(state.pollTimer);
        state.pollTimer = null;
    }

    async function triggerIngestion() {
        dom.btnIngest.disabled = true;
        showAlert(dom.pipelineFeedback, "Starting Hacker News ingestion…");
        try {
            await apiRequest("/api/ingestion/run", { method: "POST" });
            startPolling();
            await refreshPipelineStatus();
        } catch (err) {
            dom.btnIngest.disabled = false;
            showAlert(dom.pipelineFeedback, `Ingestion trigger failed: ${err.message}`);
        }
    }

    async function triggerIndexing() {
        dom.btnIndex.disabled = true;
        showAlert(dom.pipelineFeedback, "Running vector indexing pass…");
        try {
            const res = await apiRequest("/api/indexing/run", { method: "POST" });
            const d = res.data;
            if (!d.aiConfigured) {
                showAlert(dom.pipelineFeedback, "Indexing skipped: OPENAI_API_KEY is not configured.");
            } else {
                showAlert(dom.pipelineFeedback, `Indexing complete: ${d.indexed} indexed, ${d.failed} failed, ${d.unindexed} remaining.`);
            }
            await refreshPipelineStatus();
        } catch (err) {
            showAlert(dom.pipelineFeedback, `Indexing failed: ${err.message}`);
        } finally {
            dom.btnIndex.disabled = false;
        }
    }

    function setReportControlsBusy(busy, message = "") {
        dom.btnGenerate.disabled = busy;
        dom.btnDemo.disabled = busy;
        dom.windowDays.disabled = busy;
        if (busy) {
            dom.reportLoadingText.textContent = message;
            dom.reportLoading.classList.remove("hidden");
        } else {
            dom.reportLoading.classList.add("hidden");
        }
    }

    async function generateLiveReports() {
        showAlert(dom.reportError, "");
        const days = Number(dom.windowDays.value) || 7;
        setReportControlsBusy(true, `Generating live Baseline and RAG reports for the past ${days} days…`);
        try {
            const res = await apiRequest("/api/reports", {
                method: "POST",
                headers: { "Content-Type": "application/json" },
                body: JSON.stringify({ windowDays: days, demo: false })
            });
            renderComparison(res.data);
            await Promise.all([refreshTopRetrieved(), refreshPipelineStatus()]);
        } catch (err) {
            showAlert(dom.reportError,
                `Live report generation failed: ${err.message}. (Demo reports are never silently substituted; use "Load Demo Report" to view sample output.)`);
        } finally {
            setReportControlsBusy(false);
        }
    }

    async function loadDemoReports() {
        showAlert(dom.reportError, "");
        const days = Number(dom.windowDays.value) || 7;
        setReportControlsBusy(true, "Loading clearly labeled sample reports…");
        try {
            const res = await apiRequest(`/api/reports/demo?windowDays=${encodeURIComponent(days)}`);
            renderComparison(res.data);
        } catch (err) {
            showAlert(dom.reportError, `Failed to load demo report: ${err.message}`);
        } finally {
            setReportControlsBusy(false);
        }
    }

    async function loadLatestReport() {
        try {
            const res = await apiRequest("/api/reports/latest");
            if (!res.notFound && res.data) {
                renderComparison(res.data);
            }
        } catch (_) {
            // Leave empty state visible if no persisted report can be fetched.
        }
    }

    function renderComparison(data) {
        state.currentComparison = data;
        updateModeIndicator();
        dom.btnDownload.disabled = false;

        if (data.demoMode) {
            showAlert(dom.demoBanner, data.demoNotice || "DEMO MODE: Sample report displayed.");
        } else {
            showAlert(dom.demoBanner, "");
        }

        dom.metaCommunity.textContent = data.communityName || "Hacker News";
        dom.metaPeriod.textContent = data.reportingPeriod
            ? `${formatIso(data.reportingPeriod.from)} → ${formatIso(data.reportingPeriod.to)}`
            : "N/A";
        dom.metaGenerated.textContent = formatIso(data.generatedAt);
        dom.metaModel.textContent = (data.rag && data.rag.model) || (data.baseline && data.baseline.model) || "N/A";
        dom.reportMeta.classList.remove("hidden");

        const verifiedUrls = new Set(
            ((data.comparison && data.comparison.verifiedSourceUrls) || []).map(u => u.trim())
        );

        renderReportColumn(dom.baselineCard, data.baseline, "Traditional LLM (Baseline)", new Set(), data.demoMode);
        renderReportColumn(dom.ragCard, data.rag, "RAG-Powered Report", verifiedUrls, data.demoMode);

        dom.reportsEmpty.classList.add("hidden");
        dom.reportsGrid.classList.remove("hidden");

        renderComparisonTable(data.comparison);
        dom.comparisonSection.classList.remove("hidden");
    }

    function renderReportColumn(container, report, heading, verifiedUrls, demoMode) {
        clear(container);
        if (!report) return;

        const header = el("div", "report-column-header");
        header.appendChild(el("h3", "", heading));
        if (report.malformedOutput) {
            header.appendChild(el("span", "pill pill-error", "Malformed Output"));
        } else if (demoMode) {
            header.appendChild(el("span", "pill pill-demo", "Sample"));
        } else {
            header.appendChild(el("span", "pill pill-neutral", report.mode));
        }
        container.appendChild(header);

        if (report.malformedOutput) {
            const warn = el("div", "alert alert-error",
                `Malformed model response — this output failed structured validation and is not a valid report. ${report.limitationsAndUncertainty || ""}`);
            container.appendChild(warn);
            if (report.rawOutputExcerpt) {
                const pre = el("pre", "raw-excerpt", report.rawOutputExcerpt);
                container.appendChild(pre);
            }
            return;
        }

        const summaryBlock = el("div", "report-block");
        summaryBlock.appendChild(el("h4", "", "Executive Summary"));
        summaryBlock.appendChild(el("p", "report-summary", report.executiveSummary || "No summary returned."));
        container.appendChild(summaryBlock);

        const topicsBlock = el("div", "report-block");
        topicsBlock.appendChild(el("h4", "", "Major Discussion Topics (Historical Observations)"));
        if (!report.topics || report.topics.length === 0) {
            topicsBlock.appendChild(el("p", "empty-inline", "No discussion topics reported."));
        } else {
            report.topics.forEach(topic => {
                const card = el("div", "topic-item");
                card.appendChild(el("p", "item-title", topic.title || "Untitled topic"));
                card.appendChild(el("p", "item-body", topic.summary || ""));
                card.appendChild(renderSourcesList(topic.sources, verifiedUrls, demoMode));
                topicsBlock.appendChild(card);
            });
        }
        container.appendChild(topicsBlock);

        const predBlock = el("div", "report-block");
        predBlock.appendChild(el("h4", "", "Upcoming Week Predictions (Forward-Looking Inferences)"));
        if (!report.predictions || report.predictions.length === 0) {
            predBlock.appendChild(el("p", "empty-inline", "No predictions reported."));
        } else {
            report.predictions.forEach(pred => {
                const card = el("div", "prediction-item");
                card.appendChild(el("p", "item-title", pred.statement || "Prediction"));
                if (pred.rationale) {
                    card.appendChild(el("p", "item-rationale", `Rationale: ${pred.rationale}`));
                }
                card.appendChild(renderSourcesList(pred.supportingSources, verifiedUrls, demoMode));
                predBlock.appendChild(card);
            });
        }
        container.appendChild(predBlock);

        const limBlock = el("div", "report-block");
        limBlock.appendChild(el("h4", "", "Limitations & Uncertainty"));
        limBlock.appendChild(el("p", "item-body", report.limitationsAndUncertainty || "None stated."));
        container.appendChild(limBlock);
    }

    function renderSourcesList(sources, verifiedUrls, demoMode) {
        if (!sources || sources.length === 0) {
            return el("p", "empty-inline", "No source references cited.");
        }
        const ul = el("ul", "sources-list");
        sources.forEach(src => {
            const li = el("li", "source-row");
            const safeUrl = safeHttpUrl(src.url);
            const isVerified = safeUrl !== null && verifiedUrls.has(src.url.trim());

            if (isVerified) {
                li.appendChild(el("span", "pill pill-live", "Verified Source"));
            } else if (demoMode) {
                li.appendChild(el("span", "pill pill-demo", "Sample Ref"));
            } else {
                li.appendChild(el("span", "pill pill-error", "Unverified / Invalid"));
            }

            const label = src.title || src.url || src.id || "Source";
            if (safeUrl) {
                const a = el("a", "source-link", label);
                a.href = safeUrl;
                a.target = "_blank";
                a.rel = "noopener noreferrer";
                li.appendChild(a);
            } else {
                li.appendChild(el("span", "source-invalid-text", `${label} (invalid URL)`));
            }

            if (src.timestamp) {
                li.appendChild(el("span", "source-time", `(${formatIso(src.timestamp)})`));
            }
            ul.appendChild(li);
        });
        return ul;
    }

    function renderComparisonTable(comparison) {
        clear(dom.metricsTbody);
        clear(dom.observationsList);
        if (!comparison) return;

        const b = comparison.baseline;
        const r = comparison.rag;
        const rows = [
            ["Retrieved Documents", formatMetric(b.retrievedDocumentCount), formatMetric(r.retrievedDocumentCount)],
            ["Documents Supplied to Model", formatMetric(b.suppliedDocumentCount), formatMetric(r.suppliedDocumentCount)],
            ["Total Citations", formatMetric(b.totalCitations), formatMetric(r.totalCitations)],
            ["Valid Source References", formatMetric(b.validSourceReferences), formatMetric(r.validSourceReferences)],
            ["Invalid / Unsupported References", formatMetric(b.invalidOrUnsupportedReferences), formatMetric(r.invalidOrUnsupportedReferences)],
            ["Topics Without Citations", formatMetric(b.topicsWithoutCitations), formatMetric(r.topicsWithoutCitations)],
            ["Predictions Without Evidence", formatMetric(b.predictionsWithoutEvidence), formatMetric(r.predictionsWithoutEvidence)],
            ["LLM Generation Latency", formatMetric(b.llmLatencyMs, " ms"), formatMetric(r.llmLatencyMs, " ms")],
            ["End-to-End Latency", formatMetric(b.endToEndLatencyMs, " ms"), formatMetric(r.endToEndLatencyMs, " ms")],
            ["Input Tokens", formatMetric(b.inputTokens), formatMetric(r.inputTokens)],
            ["Output Tokens", formatMetric(b.outputTokens), formatMetric(r.outputTokens)]
        ];

        rows.forEach(([label, bVal, rVal]) => {
            const tr = el("tr");
            tr.appendChild(el("td", "", label));
            tr.appendChild(el("td", "", bVal));
            tr.appendChild(el("td", "", rVal));
            dom.metricsTbody.appendChild(tr);
        });

        dom.evaluationCriteria.textContent = comparison.evaluationCriteria || "";
        (comparison.observations || []).forEach(obs => {
            dom.observationsList.appendChild(el("li", "", obs));
        });
    }

    async function refreshTopRetrieved() {
        try {
            const res = await apiRequest("/api/documents/top-retrieved?limit=10");
            const items = res.data || [];
            clear(dom.topRetrievedList);
            if (items.length === 0) {
                dom.topRetrievedEmpty.classList.remove("hidden");
                dom.topRetrievedList.classList.add("hidden");
                return;
            }
            const maxCount = Math.max(...items.map(i => i.retrievalCount), 1);
            items.forEach(item => {
                const li = el("li", "bar-row");
                const top = el("div", "bar-label-row");
                const safeUrl = safeHttpUrl(item.sourceUrl);
                if (safeUrl) {
                    const a = el("a", "source-link", item.label || `HN #${item.hnId}`);
                    a.href = safeUrl;
                    a.target = "_blank";
                    a.rel = "noopener noreferrer";
                    top.appendChild(a);
                } else {
                    top.appendChild(el("span", "", item.label || `HN #${item.hnId}`));
                }
                top.appendChild(el("span", "bar-count", `${item.retrievalCount}×`));
                const track = el("div", "bar-track");
                const fill = el("div", "bar-fill");
                fill.style.width = `${Math.max(6, Math.round((item.retrievalCount / maxCount) * 100))}%`;
                track.appendChild(fill);
                li.appendChild(top);
                li.appendChild(track);
                dom.topRetrievedList.appendChild(li);
            });
            dom.topRetrievedEmpty.classList.add("hidden");
            dom.topRetrievedList.classList.remove("hidden");
        } catch (_) {
            // Keep existing state on transient errors.
        }
    }

    async function runSemanticSearch(event) {
        event.preventDefault();
        const q = dom.searchInput.value.trim();
        if (!q) return;
        showAlert(dom.searchError, "");
        dom.btnSearch.disabled = true;
        dom.btnSearch.textContent = "Searching…";
        try {
            const days = Number(dom.windowDays.value) || 7;
            const to = new Date();
            const from = new Date(to.getTime() - days * 86_400_000);
            const url = `/api/documents/search?q=${encodeURIComponent(q)}&from=${encodeURIComponent(from.toISOString())}&to=${encodeURIComponent(to.toISOString())}&limit=8`;
            const res = await apiRequest(url);
            const items = res.data || [];
            clear(dom.searchResults);
            if (items.length === 0) {
                dom.searchEmpty.textContent = "No matching indexed discussions found in this window.";
                dom.searchEmpty.classList.remove("hidden");
                dom.searchResults.classList.add("hidden");
                return;
            }
            items.forEach(doc => {
                const li = el("li", "search-result-item");
                const titleRow = el("div", "bar-label-row");
                const safeUrl = safeHttpUrl(doc.sourceUrl);
                if (safeUrl) {
                    const a = el("a", "source-link", doc.title || `HN #${doc.hnId}`);
                    a.href = safeUrl;
                    a.target = "_blank";
                    a.rel = "noopener noreferrer";
                    titleRow.appendChild(a);
                } else {
                    titleRow.appendChild(el("span", "", doc.title || `HN #${doc.hnId}`));
                }
                titleRow.appendChild(el("span", "source-time", formatIso(doc.createdAt)));
                li.appendChild(titleRow);
                const snippet = (doc.text || "").slice(0, 220);
                li.appendChild(el("p", "item-body", snippet + (doc.text && doc.text.length > 220 ? "…" : "")));
                dom.searchResults.appendChild(li);
            });
            dom.searchEmpty.classList.add("hidden");
            dom.searchResults.classList.remove("hidden");
        } catch (err) {
            clear(dom.searchResults);
            dom.searchResults.classList.add("hidden");
            showAlert(dom.searchError, `Search failed: ${err.message}`);
        } finally {
            dom.btnSearch.disabled = false;
            dom.btnSearch.textContent = "Search";
        }
    }

    function downloadMarkdownReport() {
        const d = state.currentComparison;
        if (!d) return;
        const periodText = d.reportingPeriod
            ? `${d.reportingPeriod.from} to ${d.reportingPeriod.to}`
            : "N/A";
        const modelText = (d.rag && d.rag.model) || (d.baseline && d.baseline.model) || "N/A";
        const b = d.comparison && d.comparison.baseline ? d.comparison.baseline : {};
        const r = d.comparison && d.comparison.rag ? d.comparison.rag : {};
        const lines = [
            `# CommunityPulse — ${d.communityName || "Hacker News"} Report`,
            "",
            d.demoMode ? `> **${d.demoNotice || "DEMO MODE"}**\n` : "",
            `- **Reporting Period (UTC):** ${periodText}`,
            `- **Generated At (UTC):** ${d.generatedAt || "N/A"}`,
            `- **Model:** ${modelText}`,
            "",
            ...formatReportMarkdown("RAG-Powered Report", d.rag),
            "",
            ...formatReportMarkdown("Traditional LLM (Baseline) Report", d.baseline),
            "",
            "## Measured A/B Comparison",
            "",
            "| Metric | Baseline | RAG |",
            "|---|---:|---:|",
            `| Retrieved Documents | ${formatMetric(b.retrievedDocumentCount)} | ${formatMetric(r.retrievedDocumentCount)} |`,
            `| Supplied to Model | ${formatMetric(b.suppliedDocumentCount)} | ${formatMetric(r.suppliedDocumentCount)} |`,
            `| Total Citations | ${formatMetric(b.totalCitations)} | ${formatMetric(r.totalCitations)} |`,
            `| Valid Source References | ${formatMetric(b.validSourceReferences)} | ${formatMetric(r.validSourceReferences)} |`,
            `| Invalid / Unsupported References | ${formatMetric(b.invalidOrUnsupportedReferences)} | ${formatMetric(r.invalidOrUnsupportedReferences)} |`,
            `| Topics Without Citations | ${formatMetric(b.topicsWithoutCitations)} | ${formatMetric(r.topicsWithoutCitations)} |`,
            `| Predictions Without Evidence | ${formatMetric(b.predictionsWithoutEvidence)} | ${formatMetric(r.predictionsWithoutEvidence)} |`,
            `| LLM Latency | ${formatMetric(b.llmLatencyMs, " ms")} | ${formatMetric(r.llmLatencyMs, " ms")} |`,
            `| End-to-End Latency | ${formatMetric(b.endToEndLatencyMs, " ms")} | ${formatMetric(r.endToEndLatencyMs, " ms")} |`,
            `| Input Tokens | ${formatMetric(b.inputTokens)} | ${formatMetric(r.inputTokens)} |`,
            `| Output Tokens | ${formatMetric(b.outputTokens)} | ${formatMetric(r.outputTokens)} |`,
            "",
            `**Evaluation Criteria:** ${(d.comparison && d.comparison.evaluationCriteria) || "N/A"}`,
            "",
            "### Observed Differences",
            ...((d.comparison && d.comparison.observations) || []).map(o => `- ${o}`)
        ];
        const blob = new Blob([lines.join("\n")], { type: "text/markdown;charset=utf-8" });
        const url = URL.createObjectURL(blob);
        const a = document.createElement("a");
        a.href = url;
        a.download = `communitypulse-report-${d.demoMode ? "demo" : "live"}.md`;
        document.body.appendChild(a);
        a.click();
        a.remove();
        URL.revokeObjectURL(url);
    }

    function formatReportMarkdown(heading, report) {
        if (!report) return [];
        if (report.malformedOutput) {
            return [`## ${heading}`, "", `> **Malformed Output:** ${report.limitationsAndUncertainty}`];
        }
        const formatRef = (s) => {
            const safe = safeHttpUrl(s.url);
            return safe ? `${s.title || safe} (${safe})` : `${s.title || "Source"} (invalid URL omitted)`;
        };
        const out = [`## ${heading}`, "", "### Executive Summary", report.executiveSummary || "None", "", "### Major Discussion Topics"];
        (report.topics || []).forEach(t => {
            out.push(`- **${t.title}**: ${t.summary}`);
            (t.sources || []).forEach(s => out.push(`  - Source: ${formatRef(s)}`));
        });
        out.push("", "### Upcoming Week Predictions");
        (report.predictions || []).forEach(p => {
            out.push(`- **${p.statement}** — *Rationale:* ${p.rationale}`);
            (p.supportingSources || []).forEach(s => out.push(`  - Evidence: ${formatRef(s)}`));
        });
        out.push("", "### Limitations & Uncertainty", report.limitationsAndUncertainty || "None");
        return out;
    }

    dom.btnIngest.addEventListener("click", triggerIngestion);
    dom.btnIndex.addEventListener("click", triggerIndexing);
    dom.btnRefresh.addEventListener("click", () => {
        refreshPipelineStatus();
        refreshTopRetrieved();
    });
    dom.btnGenerate.addEventListener("click", generateLiveReports);
    dom.btnDemo.addEventListener("click", loadDemoReports);
    dom.btnDownload.addEventListener("click", downloadMarkdownReport);
    dom.searchForm.addEventListener("submit", runSemanticSearch);

    refreshPipelineStatus();
    refreshTopRetrieved();
    loadLatestReport();
})();
