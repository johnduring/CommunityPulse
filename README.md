# CommunityPulse

CommunityPulse collects recent **Hacker News** discussions, indexes them into **PostgreSQL with pgvector**, generates a weekly **Community Voices** report (past 7-day synthesis + upcoming 7-day predictions), and runs an evidence-based **A/B comparison** between traditional LLM generation and Retrieval-Augmented Generation (RAG).

## Technology Stack

- **Backend:** Java 21, Spring Boot 3.5.16, Spring AI 1.1.8, JDBC (`JdbcClient`), Liquibase
- **AI Models (default):** OpenAI `gpt-4o-mini` (report generation) and `text-embedding-3-small` (1536-dim embeddings)
- **Data Store:** PostgreSQL 16 + `pgvector` (HNSW cosine index)
- **Data Source:** Algolia Hacker News Search API (`https://hn.algolia.com/api/v1`)
- **Frontend:** Static HTML, CSS, and vanilla JavaScript served directly by Spring Boot (`src/main/resources/static/`)
- **Build & Runtime:** Maven, Docker Compose, JUnit 5, Mockito, Testcontainers

## Quick Start (Docker Compose)

1. Copy `.env.example` to `.env` (git-ignored) and set a database password (and optionally your OpenAI API key):
   ```bash
   cp .env.example .env
   ```
   ```env
   DB_USERNAME=communitypulse
   DB_PASSWORD=choose-a-local-password
   OPENAI_API_KEY=sk-...   # Optional: leave blank to explore Demo Mode
   ```
2. Start PostgreSQL (with pgvector) and the application:
   ```bash
   docker compose up --build
   ```
3. Open [http://localhost:8080](http://localhost:8080).

### Running Locally Without Docker for the App

If you already have a PostgreSQL 16 + `pgvector` instance running on `localhost:5432`:

```bash
export DB_USERNAME=communitypulse
export DB_PASSWORD=your-password
export OPENAI_API_KEY=sk-...   # Optional
mvn spring-boot:run
```

## Demo Mode vs. Live Mode

- **Live Mode (`OPENAI_API_KEY` set):** Ingestion collects Hacker News stories and top-level comments, embeds them into `pgvector`, and **Generate Reports** runs both Baseline and RAG reports using the same model, instructions, and UTC date window.
- **Demo Mode (`OPENAI_API_KEY` unset):** The app still boots. Live generation endpoints (`POST /api/reports`, `GET /api/documents/search`) return HTTP `503 Service Unavailable` rather than silently substituting fake data. Click **Load Demo Report** (`GET /api/reports/demo`) to inspect clearly labeled sample reports with `N/A` runtime metrics.

## REST API Endpoints

| Method & Path | Description |
|---|---|
| `POST /api/ingestion/run` | Triggers asynchronous Hacker News ingestion (`202` or `409` if running) |
| `GET /api/ingestion/runs/latest` | Latest ingestion run status and counts (`200` or `404`) |
| `POST /api/indexing/run` | Manually runs a vector embedding pass for `PENDING` / retriable `FAILED` docs |
| `GET /api/indexing/status` | Document counts (`total`, `indexed`, `pending`, `failed`), coverage %, AI status |
| `GET /api/documents/search?q=&from=&to=&limit=` | Date-filtered semantic search over indexed discussions |
| `GET /api/documents/top-retrieved?limit=10` | Most frequently retrieved discussions across RAG reports |
| `POST /api/reports` | Generates paired Baseline + RAG reports and A/B metrics (`{windowDays, demo}`) |
| `GET /api/reports/latest` | Latest persisted A/B comparison (`200` or `404`) |
| `GET /api/reports/demo?windowDays=7` | Clearly labeled static sample comparison (no live AI calls) |
| `GET /actuator/health` | Application health check |

## Architecture & Security Notes

- **Modular monolith, package-by-feature:** `ingestion`, `document`, `retrieval`, `report`, `comparison`, `config`.
- **A/B fairness:** Both Baseline and RAG share `ReportPromptFactory`, `LlmReportRunner`, identical system instructions, model settings (`gpt-4o-mini`, `temperature: 0.2`, `JSON_OBJECT`), and a single captured UTC reporting window. `BaselineReportGenerator` has no dependency on `SemanticRetriever`.
- **Citation verification:** Validates cited URLs strictly against the exact documents supplied in the final RAG prompt (after token-budget truncation with a 15% safety margin). A valid URL confirms presence in supplied context, **not** factual accuracy or claim entailment.
- **Untrusted content defenses:** HTML tags are stripped before entity decoding; closing XML delimiters in retrieved text are neutralized before prompt insertion; the frontend renders all external/model text via `textContent` (zero `innerHTML`) and validates external links to `http:` / `https:` only.
- **Known limitations:** Single-instance in-process ingestion lock; Algolia index completeness and per-day caps; approximate ~4 chars/token budget heuristic; predictions are forward-looking LLM inferences, not statistical forecasts.

## Running Tests & Coverage

```bash
mvn test
```

JaCoCo generates an HTML/CSV coverage report at `target/site/jacoco/` automatically during `mvn test`.

Testcontainers integration tests (`DocumentRepositoryTest`, `VectorRetrievalIntegrationTest`, `ReportComparisonRepositoryTest`) run automatically when Docker is available and are skipped otherwise.

## AI-Assisted Development Workflow

CommunityPulse was built in seven structured phases with human approval checkpoints between phases:
1. Architecture, assumptions, data model, and API contracts.
2. Maven scaffolding, Liquibase schema, and Hacker News ingestion.
3. Embeddings, pgvector indexing with `PENDING`/`INDEXED`/`FAILED` retries, and multi-query semantic retrieval.
4. Shared-prompt RAG vs. Baseline report generation, deterministic A/B metrics, persistence, and Demo Mode.
5. Static HTML/CSS/vanilla JS dashboard and prompt-supplied citation refinements.
6. Independent subagent code reviews (Architecture/RAG, Security/Frontend, Test Coverage), JaCoCo coverage analysis, and defect resolution.
7. Clean-checkout end-to-end validation.

## Known Limitations & Validation Status

- **Single-instance concurrency guards:** Ingestion, indexing, and live report generation use in-process guards (`AtomicBoolean` / `ReentrantLock`) suitable for a single-instance deployment.
- **Approximate context token budget:** Uses a conservative ~4 chars/token heuristic with a 15% safety margin (`0.85`).
- **Predictions vs. facts:** Predictions are forward-looking LLM inferences grounded in recent discussions, not statistical forecasts; valid cited URLs confirm presence in prompt-supplied context, not factual accuracy or claim entailment.
- **Pending live validation:** Docker Compose, PostgreSQL 16 + `pgvector` Testcontainers tests, live Algolia/OpenAI API calls, and live browser verification require an environment with Docker and an OpenAI API key.

