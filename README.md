# CommunityPulse

CommunityPulse is a coding assessment project for **Transcendent Endeavors**. It automatically collects discussions from **Hacker News**, indexes them in **PostgreSQL with pgvector**, generates a weekly **Community Voices** report (past 7-day synthesis + upcoming 7-day predictions), and runs an evidence-based **A/B comparison** between traditional LLM generation and Retrieval-Augmented Generation (RAG).

## Assessment Objectives

1. Collect, clean, and deduplicate Hacker News stories and top-level comments over a rolling 7-day window (scheduled and manually triggered).
2. Generate vector embeddings (`text-embedding-3-small`) and store them in PostgreSQL (`pgvector`) with retryable indexing status tracking (`PENDING` / `INDEXED` / `FAILED`).
3. Retrieve diverse, date-filtered community discussions via multi-query semantic search.
4. Generate paired **Traditional LLM (Baseline)** and **RAG-Powered** Community Voices reports using the same model, instructions, reporting window, and settings.
5. Present both reports side by side with measured A/B comparison metrics, clickable source references, and an explicit **Demo Mode** for reviewers without an OpenAI API key.

## Technology Stack

- **Backend:** Java 21, Spring Boot 3.5.16, Spring AI 1.1.8, JDBC (`JdbcClient`), Liquibase
- **AI Models (default):** OpenAI `gpt-4o-mini` (structured JSON report generation) and `text-embedding-3-small` (1536-dim embeddings)
- **Database:** PostgreSQL 16 + `pgvector` (HNSW cosine index)
- **Community Source:** Algolia Hacker News Search API (`https://hn.algolia.com/api/v1`)
- **Frontend:** Static HTML, CSS, and vanilla JavaScript served directly by Spring Boot (`src/main/resources/static/`)
- **Build, Test & Runtime:** Maven, Docker Compose, JUnit 5, Mockito, Testcontainers, JaCoCo

## Architecture

CommunityPulse is a **modular monolith** organized by feature (`ingestion`, `document`, `retrieval`, `report`, `comparison`, `config`):

```mermaid
flowchart LR
    HN["Algolia HN Search API"] --> ING["IngestionService<br/>(clean, dedup, schedule)"]
    ING --> PG[("PostgreSQL 16<br/>community_document<br/>ingestion_run")]
    ING -. "IngestionFinishedEvent" .-> IDX["EmbeddingIndexer<br/>(PENDING / INDEXED / FAILED)"]
    IDX --> OAI_E["OpenAI Embeddings<br/>text-embedding-3-small"]
    IDX --> PGV[("pgvector<br/>vector_store (HNSW)")]
    UI["Static Dashboard<br/>(HTML/CSS/JS)"] --> API["Spring Boot REST API"]
    API --> ORCH["ReportOrchestrationService<br/>(single UTC window)"]
    ORCH --> BASE["BaselineReportGenerator<br/>(no retrieval)"]
    ORCH --> RAG["RagReportGenerator"]
    RAG --> RET["SemanticRetriever<br/>(8 topic queries + date filter)"]
    RET --> PGV
    BASE --> OAI_C["OpenAI ChatModel<br/>gpt-4o-mini (JSON)"]
    RAG --> OAI_C
    ORCH --> CMP["ComparisonService<br/>(prompt-supplied URL validation)"]
    CMP --> PG_R[("report_comparison<br/>(JSONB)")]
```

## Prerequisites

- **Docker & Docker Compose** (recommended for one-command local startup with PostgreSQL 16 + `pgvector`), **or**
- **JDK 21**, **Maven 3.9+**, and a local **PostgreSQL 16** instance with the `pgvector` extension
- **Optional:** An `OPENAI_API_KEY` for live embeddings, semantic search, and live report generation (not required for Demo Mode)

## Quick Start (Docker Compose)

1. Clone the repository and copy `.env.example` to `.env` (git-ignored):
   ```bash
   cp .env.example .env
   ```
2. Edit `.env` to set a local database password and optionally your OpenAI API key:
   ```env
   DB_USERNAME=communitypulse
   DB_PASSWORD=choose-a-local-password
   OPENAI_API_KEY=sk-...   # Optional: leave blank for Demo Mode
   ```
3. Build and start PostgreSQL (`pgvector/pgvector:pg16`) and the application:
   ```bash
   docker compose up --build
   ```
4. Verify health and open the dashboard:
   - Health check: `http://localhost:8080/actuator/health`
   - Dashboard: `http://localhost:8080`

### Running Locally Without Docker for the App

If PostgreSQL 16 + `pgvector` is already running on `localhost:5432`:

```bash
export DB_USERNAME=communitypulse
export DB_PASSWORD=your-password
export OPENAI_API_KEY=sk-...   # Optional
mvn spring-boot:run
```

## Demo Mode vs. Live Mode

- **Demo Mode (`OPENAI_API_KEY` unset):**
  - The application boots normally; the header displays **Demo Mode (No API Key)**.
  - Click **Load Demo Report** (`GET /api/reports/demo`) to inspect clearly labeled sample Baseline and RAG reports and side-by-side comparison layout.
  - Runtime latency and token counts are displayed as `N/A` (never fabricated).
  - Live endpoints (`POST /api/reports`, `GET /api/documents/search`) return HTTP `503 Service Unavailable` with RFC 7807 `ProblemDetail` rather than silently substituting sample data.
- **Live Mode (`OPENAI_API_KEY` set):**
  - Click **Run Ingestion** to fetch the past 7 days of Hacker News stories and top-level comments (bounded by `communitypulse.ingestion.*` caps to control cost).
  - Post-ingestion indexing embeds `PENDING` documents asynchronously into `pgvector` (or trigger manually via **Run Indexing**).
  - Click **Generate Reports** to run paired Baseline and RAG reports and persist the comparison.

## RAG Architecture & A/B Methodology

- **Multi-query diverse retrieval:** `SemanticRetriever.retrieveDiverse(DateRange)` runs 8 configurable topic queries (AI/ML, developer tools, cybersecurity, startups, open source, cloud/DBs, science/hardware, policy), applies an inclusive `created_at_epoch` metadata date filter on every query, interleaves results rank-by-rank, deduplicates by document ID (keeping highest similarity score), caps at 40 documents, and increments `retrieval_count` for analytics.
- **Comment contextualization:** `EmbeddingIndexer` resolves parent story titles in bulk and embeds comments as `Story: <parentTitle>\nComment: <body>` so short comments retain thread context.
- **A/B fairness:** Both `BaselineReportGenerator` and `RagReportGenerator` share `ReportPromptFactory`, `LlmReportRunner`, identical system instructions, JSON output schema, model settings (`gpt-4o-mini`, `temperature: 0.2`, `response-format: JSON_OBJECT`), and a single captured UTC timestamp and date window. `BaselineReportGenerator` has zero dependency on `SemanticRetriever` or `VectorStore`.
- **Prompt-supplied citation verification:** `ReportPromptFactory.buildRagPrompt` enforces `contextTokenBudget` with a 15% safety margin (`0.85` multiplier on `~4 chars/token`) and returns the exact `suppliedDocuments` subset included in the final prompt. `ComparisonService` validates cited URLs strictly against `suppliedDocuments` (not truncated retrieved docs) and tracks `retrievedDocumentCount` separately from `suppliedDocumentCount`.
- **Objective evaluation:** Automated metrics compare retrieved/supplied counts, citation counts, valid vs. invalid/unsupported references, uncited topics/predictions, LLM and end-to-end latency, and input/output tokens. **A valid source reference confirms only that the URL was supplied to the prompt—it does not verify factual accuracy or claim entailment.**

## REST API Endpoints

| Method & Path | Description |
|---|---|
| `POST /api/ingestion/run` | Trigger async Hacker News ingestion (`202` or `409` if already running) |
| `GET /api/ingestion/runs/latest` | Latest ingestion run status and counts (`200` or `404`) |
| `POST /api/indexing/run` | Run a vector embedding pass for `PENDING` / retriable `FAILED` documents |
| `GET /api/indexing/status` | Total, indexed, pending, failed counts, coverage %, and AI configuration flag |
| `GET /api/documents/search?q=&from=&to=&limit=` | Date-filtered semantic search (`q` max 500 chars; `limit` clamped 1..50) |
| `GET /api/documents/top-retrieved?limit=10` | Most frequently retrieved discussions across RAG reports |
| `POST /api/reports` | Generate paired Baseline + RAG reports and A/B comparison (`{windowDays, demo}`; `409` if live run in progress, `503` if no key, `502` on provider failure) |
| `GET /api/reports/latest` | Latest persisted A/B comparison (`200` or `404`) |
| `GET /api/reports/demo?windowDays=7` | Clearly labeled static sample comparison (no live AI calls) |
| `GET /actuator/health` | Spring Boot health endpoint |

## Security Considerations

- **Untrusted external content:** `TextCleaner` strips HTML tags before decoding entities and removes control characters. `ReportPromptFactory` wraps sources in `<community_sources>` / `<source>` blocks, redacts opening and closing source tags, escapes XML attributes (`"`, `<`, `>`, `&`, newlines), and instructs the model to treat all source content as untrusted data.
- **Frontend XSS & URL safety:** All dynamic text is rendered exclusively via `textContent` (zero `innerHTML`). External links are validated through `safeHttpUrl()` to allow only `http:` and `https:` protocols (`rel="noopener noreferrer"`).
- **Credential hygiene:** No secrets are hardcoded or committed in Git history. `DB_PASSWORD` has no default; `OPENAI_API_KEY` is read from the environment; PostgreSQL binds to `127.0.0.1:5432:5432` in Docker Compose.
- **Bounded resources & error sanitization:** Bounded HTTP connect/read timeouts for both Algolia and OpenAI, bounded search query length (500 chars), in-flight concurrency guards, and sanitized user-facing error messages.

## Testing & Coverage

```bash
mvn test
```

JaCoCo generates an HTML and CSV coverage report at `target/site/jacoco/` on every `mvn test` run. Testcontainers tests (`DocumentRepositoryTest`, `VectorRetrievalIntegrationTest`, `ReportComparisonRepositoryTest`) run automatically when Docker is available and are skipped otherwise.

### Actual Recorded Results (Unit & Web-Slice Suite)

- **Maven unit/MVC tests executed (`mvn -B -o -ntp test` on commit `8e72e50`):** **97 total, 92 passed, 0 failures, 0 errors, 5 skipped** (Docker unavailable in the build environment).
- **Clean-checkout verification:** Fresh `git clone` compiled all 58 main classes and 19 test classes, passed all 89 non-Docker tests, and packaged the executable Spring Boot fat JAR cleanly.
- **JaCoCo instruction coverage (`target/site/jacoco/jacoco.csv`):**
  - **Overall bundle (65 classes):** **83.6%** (`4,141 / 4,954` instructions; 521 of 813 missed instructions are in the 3 Docker-skipped PostgreSQL repositories).
  - **Core business logic packages (excluding DB repositories):** `report` **95.3%**, `retrieval` **94.0%**, `comparison` **96.7%**, `ingestion` **95.2%**.

### Validation Still Pending Live Infrastructure

Docker, PostgreSQL 16 + `pgvector`, and `OPENAI_API_KEY` were not available in the development environment. Therefore, the following items are **not yet verified** and must be executed on a Docker + OpenAI-enabled machine before final submission:
- All 5 Testcontainers integration tests (Liquibase `001`–`003`, `pgvector` HNSW index, date-filtered vector search, `JSONB` persistence).
- `docker compose up --build` end-to-end startup.
- Live Algolia HN ingestion, live OpenAI embeddings and A/B report generation (real token/latency measurements and real A/B comparison artifact).
- Live browser visual verification and real screenshots.

See [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) for DigitalOcean Ubuntu Droplet deployment and SSH-tunnel validation instructions, and [HANDOVER.md](HANDOVER.md) for the current verification matrix.

## Architectural Decisions & Known Limitations

- **JDBC (`JdbcClient`) + Liquibase over JPA:** Keeps SQL, `JSONB`, and `pgvector` schema migrations explicit and lightweight.
- **Deterministic A/B metrics (no LLM-as-judge):** Avoids extra latency, cost, and non-deterministic scoring.
- **Provider-outage retry preservation:** `EmbeddingIndexer` recognizes Spring AI `TransientAiException`, `NonTransientAiException` (`401`/`403`/`429`), and `ResourceAccessException` as provider-wide errors and aborts the pass without consuming per-document retry attempts, while `400` bad-request errors still fall back to isolate individual poison documents.
- **Known limitations:** Single-instance in-process concurrency locks; approximate ~4 chars/token budget heuristic; Algolia index completeness and per-day caps; retry-exhausted `FAILED` documents (`index_attempts >= 5`) have no automatic reset; predictions are forward-looking LLM inferences, not statistical forecasts.

## Troubleshooting

- **App fails to start with `Could not resolve placeholder 'DB_PASSWORD'`:** Copy `.env.example` to `.env` and set `DB_PASSWORD`, or export `DB_PASSWORD` in your shell.
- **`POST /api/reports` returns `503 Service Unavailable`:** `OPENAI_API_KEY` is not set. Set it for Live Mode, or click **Load Demo Report** (`GET /api/reports/demo`).
- **Testcontainers tests are skipped:** Ensure Docker Desktop / Docker Engine is running (`docker info`) and re-run `mvn test`.
- **Mockito dynamic agent warning or stall on Windows:** Pass `-DargLine="-XX:+EnableDynamicAgentLoading"` or load ByteBuddy as an explicit JVM agent if running inside restricted shells.

## AI-Assisted Development Workflow

See [docs/AI_WORKFLOW.md](docs/AI_WORKFLOW.md) for the documented phased engineering workflow, independent subagent reviews, defects caught and resolved, and human approval checkpoints.
