# CommunityPulse — Handover & Status

**Current phase:** Phase 6 completed (pending review before Phase 7).

## Completed Phases

| Phase | Commit | Summary |
|---|---|---|
| Phase 1 | — | Architecture, assumptions, data model, API contracts approved |
| Phase 2 | `56ceec6` | Maven scaffolding (Boot 3.5.16, Spring AI 1.1.8 BOM), Liquibase `001`, Algolia HN client, cleaner/dedup, scheduler & manual trigger |
| Phase 3 | `02de733` | Liquibase `002` (`pgvector` HNSW), `EmbeddingIndexer` (`PENDING`/`INDEXED`/`FAILED` retry), `SemanticRetriever` (multi-query diverse retrieval + date filter + retrieval frequency tracking) |
| Phase 4 | `1abeb41` | Shared prompts & parser, `BaselineReportGenerator` & `RagReportGenerator`, deterministic `ComparisonService`, Liquibase `003` (`JSONB` persistence), Demo Mode, `/api/reports` endpoints |
| Phase 5 | `a6964ab` | Backend refinements (prompt-supplied citation verification, 15% token-budget safety margin, parent-title comment context, enriched indexing stats) + responsive HTML/CSS/vanilla JS dashboard (`index.html`, `styles.css`, `app.js`) + Markdown export |
| Phase 6 | *(this commit)* | Independent subagent reviews (Architecture/RAG, Security/Frontend, Test Coverage), JaCoCo coverage (`83.7%` overall / `~95%` on core logic), High & Medium defect fixes, 19 new unit tests (`93` total, `88` passed, `5` skipped without Docker) |

## Phase 6 Review & Defect Resolution Highlights

- **High-severity defects resolved:**
  1. Capped `GET /api/documents/search?q=` at 500 characters (`400 Bad Request`).
  2. Added bounded HTTP connect (`10s`) and read (`60s`) timeouts for Spring AI OpenAI calls via `AiHttpConfig`.
  3. Added an in-flight concurrency guard (`AtomicBoolean`) on live `POST /api/reports` returning `409 Conflict` (`ReportInProgressException`), while keeping Demo Mode unblocked.
  4. Hardened `IngestionService` against `RejectedExecutionException` / `Error` (always releases `running` guard) and eliminated the `ApplicationReadyEvent` startup race via `SmartInitializingSingleton`.
  5. Separated `vectorStore.add(...)` from `documents.markIndexed(...)` in `EmbeddingIndexer` and short-circuited provider-wide errors (`401`/`403`/`429`/`5xx`/network) without firing 50 individual retries.
  6. Decoupled post-ingestion indexing onto a dedicated `indexingExecutor` so it never blocks `ingestionExecutor` or Spring's `TaskScheduler`.
- **Medium/Low defects resolved:**
  - Escaped XML attribute quotes/tags/newlines and redacted both opening and closing `<source>`/`<community_sources>` tags in `ReportPromptFactory`.
  - Moved `AiProviderException` to `com.communitypulse.config` and wrapped `VectorStore` errors in `SemanticRetriever.search()` (`502 Bad Gateway`).
  - Sanitized persisted/returned error messages in `IngestionService` and `ReportOutputParser`; accepted ISO-8601 offsets (`+00:00`) in `ReportOutputParser`.
  - Fixed `app.js` wiping indexing status feedback after `refreshPipelineStatus()`, completed Markdown export (null guards, missing metrics, observations, `safeHttpUrl`), added `:focus-visible`, `prefers-reduced-motion`, mobile `.search-form` wrapping, and search loading/error cleanup.
  - Bound Postgres port to `127.0.0.1:5432:5432` in `docker-compose.yml` and added empty-collection guard in `DocumentRepository.markIndexed()`.
  - Verified Spring AI 1.1.8 `PgVectorStore` bytecode matches Liquibase `002-vector-store.sql` (`vector_store`, `id UUID`, `content TEXT`, `metadata JSON`, `embedding vector(1536)`).
  - Scanned Git history for secrets: clean.

## Outstanding Validation Blockers (Not Yet Verified)

Environment check confirmed `DOCKER=False`, `PSQL=False`, `OPENAI_API_KEY_SET=False`:

1. **Docker & Docker Compose:** `Dockerfile` build and `docker compose up` have not been executed.
2. **PostgreSQL 16 + pgvector + Liquibase:** Migrations `001`–`003`, `JSONB` persistence, `pgvector` HNSW index, and all 5 Testcontainers tests (`DocumentRepositoryTest`, `VectorRetrievalIntegrationTest`, `ReportComparisonRepositoryTest`) remain skipped without Docker.
3. **Live Algolia HN Search API & OpenAI API:** Tested only against mocks (`MockRestServiceServer`, `ChatModel`, `VectorStore`).
4. **Live Browser Verification:** Dashboard assets are verified via `MockMvc` (`FrontendAssetsTest`) and static review, not yet visually rendered in a browser against a running server.
5. **Claude Code `/insights`:** Not applicable in this environment (Claude Code CLI not used); AI-assisted workflow evidence is documented directly in `README.md`, `HANDOVER.md`, and Git commit history.

## Next Step (Phase 7)

Run clean-checkout validation (`docker compose up --build`), execute the 5 Testcontainers integration tests, verify live Algolia + OpenAI end-to-end flow, capture real browser screenshots, and finalize `README.md`.
