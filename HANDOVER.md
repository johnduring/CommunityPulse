# CommunityPulse — Handover & Status

**Current phase:** Phase 5 completed (pending review before Phase 6).

## Completed Phases

| Phase | Commit | Summary |
|---|---|---|
| Phase 1 | — | Architecture, assumptions, data model, API contracts approved |
| Phase 2 | `56ceec6` | Maven scaffolding (Boot 3.5.16, Spring AI 1.1.8 BOM), Liquibase `001`, Algolia HN client, cleaner/dedup, scheduler & manual trigger |
| Phase 3 | `02de733` | Liquibase `002` (`pgvector` HNSW), `EmbeddingIndexer` (`PENDING`/`INDEXED`/`FAILED` retry), `SemanticRetriever` (multi-query diverse retrieval + date filter + retrieval frequency tracking) |
| Phase 4 | `1abeb41` | Shared prompts & parser, `BaselineReportGenerator` & `RagReportGenerator`, deterministic `ComparisonService`, Liquibase `003` (`JSONB` persistence), Demo Mode, `/api/reports` endpoints |
| Phase 5 | *(this commit)* | Backend refinements (prompt-supplied citation verification, 15% token-budget safety margin, parent-title comment context, enriched indexing stats) + responsive HTML/CSS/vanilla JS dashboard (`index.html`, `styles.css`, `app.js`) + Markdown export |

## Key Architectural Decisions (Phase 5)

1. **Prompt-supplied vs. retrieved document distinction:** `ReportPromptFactory.buildRagPrompt` returns `RagPrompt(prompt, suppliedDocuments)`. `ComparisonService` validates citations **only** against `suppliedDocuments` (the exact sources included in the prompt after budget truncation), and exposes `verifiedSourceUrls` so the UI badges each citation accurately.
2. **Context token budget safety margin:** Applies a 15% safety margin (`0.85` multiplier on `contextTokenBudget * 4` chars) to account for tokenizer variance and XML wrapper tags.
3. **Comment embedding contextualization:** `EmbeddingIndexer` resolves parent story titles in bulk via `DocumentRepository.findTitlesByHnIds` and prepends `Story: <title>\nComment: <body>` before embedding.
4. **Zero-build static dashboard:** Served from `src/main/resources/static/` without Node.js or SPA toolchains. All dynamic text uses `textContent` (no `innerHTML`), and external links pass `safeHttpUrl()` (`http:`/`https:` only).
5. **Honest Demo Mode & error handling:** Failed live calls show RFC 7807 error details and never silently substitute demo reports. Malformed model outputs are flagged with an error banner rather than rendered as valid reports.

## Outstanding Validation Blockers (Not Yet Verified)

The following components have **not** been executed in this environment because Docker is not installed and no live API credentials have been run:

1. **Docker & Docker Compose:** `Dockerfile` build and `docker compose up` have not been executed.
2. **PostgreSQL 16 + pgvector + Liquibase:** Migrations `001`–`003`, `JSONB` persistence, `pgvector` HNSW index, and all 5 Testcontainers tests (`DocumentRepositoryTest`, `VectorRetrievalIntegrationTest`, `ReportComparisonRepositoryTest`) remain skipped without Docker.
3. **Live Algolia HN Search API:** Tested only against `MockRestServiceServer`.
4. **Live OpenAI API (`gpt-4o-mini` & `text-embedding-3-small`):** Tested only against mocked `ChatModel` and `VectorStore`.
5. **Browser visual inspection:** Dashboard HTML/CSS/JS is verified via `MockMvc` (`FrontendAssetsTest`) and code inspection, not yet rendered in a live browser against a running Spring Boot + PostgreSQL instance.

## Next Steps (Phase 6 & Phase 7)

- **Phase 6:** Independent code review, test coverage review, defect fixes, and executing Testcontainers tests once Docker is available.
- **Phase 7:** Clean-checkout validation via `docker compose up`, live Algolia + OpenAI smoke test, and final README polish.
