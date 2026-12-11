# CommunityPulse — Handover & Final Validation Checklist

**Current status:** All 7 implementation, review, unit-testing, and documentation phases are complete. **The project is NOT yet declared submission-ready** because Docker, PostgreSQL 16 (`pgvector`), and `OPENAI_API_KEY` were unavailable in the development environment.

## Verification Status Matrix

| Category | Status | Evidence |
|---|---|---|
| Implementation (Phases 1–6) | **Completed** | Modular monolith (`58` main classes, `19` test classes, static HTML/CSS/JS dashboard, 3 Liquibase migrations, Docker Compose) |
| Unit & Web-Slice Tests | **Verified** | `mvn -B -o -ntp test`: **97 total, 92 passed, 0 failures, 0 errors, 5 skipped** |
| JaCoCo Code Coverage | **Verified** | **83.6%** overall (`4,141 / 4,954` instr); **94.0%–96.7%** across core business logic packages |
| Clean-Checkout Build & Fat JAR | **Verified** | Fresh `git clone` compiled, passed 89 tests, and packaged `communitypulse-0.1.0-SNAPSHOT.jar` |
| Git & Secret Hygiene | **Verified** | Clean `git status`, `.env`/`.tools/`/`target/` excluded, full `git log --all -p` secret scan clean |
| Testcontainers / PostgreSQL / pgvector | **Pending** | 5 tests skipped (`DOCKER=False`): `DocumentRepositoryTest` (3), `VectorRetrievalIntegrationTest` (1), `ReportComparisonRepositoryTest` (1) |
| Docker Compose Deployment | **Pending** | `docker compose up --build` not executed (`DOCKER=False`) |
| Live Algolia & OpenAI Validation | **Pending** | `OPENAI_API_KEY_SET=False`; real ingestion, embeddings, token/latency metrics, and real A/B report not yet executed |
| Live Browser Verification & Screenshots | **Pending** | Static assets verified via `MockMvc` (`FrontendAssetsTest`); live browser visual check not yet run |

## Exact Commands to Complete Final Validation

For full Ubuntu DigitalOcean Droplet setup, private GitHub deploy-key cloning, UFW hardening, and SSH-tunnel access (`127.0.0.1:8080`), see **[docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)**.

Summary checklist on the Droplet (with Docker Engine, JDK 21, Maven, and `OPENAI_API_KEY`):

### 1. Run Full Test Suite Including All 5 Testcontainers Integration Tests
```bash
git clone <path-or-url-to-CommunityPulse> communitypulse-validate
cd communitypulse-validate
mvn clean test
```
Verify: **97 tests run, 97 passed, 0 skipped, 0 failures** and inspect `target/site/jacoco/index.html`.

### 2. Clean-Checkout Docker Compose Startup
```bash
cp .env.example .env
# Edit .env: set DB_PASSWORD and OPENAI_API_KEY
docker compose up --build
```
Verify:
- `curl http://localhost:8080/actuator/health` returns `{"status":"UP"}`
- Dashboard loads at `http://localhost:8080` showing **Live Mode**

### 3. Live End-to-End Flow & A/B Comparison
1. In the dashboard, click **Run Ingestion** (or `curl -X POST http://localhost:8080/api/ingestion/run`). Wait for `SUCCEEDED` and verify indexed coverage reaches ~100%.
2. Click **Run Ingestion** a second time and verify `duplicates > 0` and no duplicate rows are created.
3. Run a semantic search query in the **Semantic Search** panel.
4. Click **Generate Reports** (7-day window) and verify:
   - Both Baseline and RAG reports display the same model and UTC reporting period.
   - Real latency (`ms`) and token counts appear in the **Measured A/B Comparison** table.
   - RAG citations show **Verified Source** badges matching prompt-supplied URLs.
5. Restart the app container (`docker compose restart app`), refresh `http://localhost:8080`, and verify the latest report reloads from PostgreSQL (`GET /api/reports/latest`).
6. Click **Download Markdown** and save a sanitized copy of the real A/B comparison (e.g., `docs/sample-live-comparison.md`) plus desktop/mobile screenshots for `README.md`.
7. Test Demo Mode by clicking **Load Demo Report** and confirming `DEMO MODE` banner and `N/A` runtime metrics.

### 4. Git Author Identity Check (Before Publishing)
Repo-local identity is currently set to `johnduring <johnduring@users.noreply.github.com>`. Confirm this matches your GitHub email before pushing to a remote.
