# AI-Assisted Engineering Workflow — CommunityPulse

This document records the actual AI-assisted engineering process used to build and review CommunityPulse. No tool usage statistics, test runs, or validation results have been fabricated.

## 1. Phased Delivery with Human Approval Checkpoints

Development followed a strict seven-phase workflow with an explicit human review and approval gate between every phase:

| Phase | Commit | Scope | Human Checkpoint |
|---|---|---|---|
| **Phase 1** | — | Requirements analysis, assumptions, data model, API contracts, Spring Boot 3.5.x / Spring AI 1.1.x compatibility | Approved with architecture adjustments (Liquibase, `com.communitypulse`, retryable indexing status, multi-query retrieval, measured A/B metrics, Demo Mode) |
| **Phase 2** | `56ceec6` | Maven scaffolding (Boot 3.5.16, Spring AI 1.1.8 BOM verified against Maven Central), Liquibase `001`, Algolia HN client, `TextCleaner`, dedup, scheduler, manual trigger | Reviewed & approved |
| **Phase 3** | `02de733` | Liquibase `002` (`pgvector` HNSW), `EmbeddingIndexer`, `SemanticRetriever` (8-query diverse retrieval + date filter + retrieval frequency tracking); Spring AI 1.1.8 APIs verified via `javap` | Reviewed & approved |
| **Phase 4** | `1abeb41` | Shared `ReportPromptFactory` & `ReportOutputParser`, `BaselineReportGenerator`, `RagReportGenerator`, deterministic `ComparisonService`, Liquibase `003` (`JSONB`), `DemoReportProvider`, `/api/reports` API | Reviewed & approved |
| **Phase 5** | `a6964ab` | Backend refinements (prompt-supplied citation validation, 15% token-budget safety margin, parent-title comment context, corpus coverage metrics) + responsive HTML/CSS/vanilla JS dashboard + Markdown export | Reviewed & approved |
| **Phase 6** | `0594fd1` & `cc5e111` | Parallel independent subagent reviews, JaCoCo coverage setup, High/Medium defect resolution, 19+ new unit tests, plus follow-up fix for human Phase 6 code review | Human reviewer caught 2 indexing defects (P1/P2) on `0594fd1`; fixed and verified in `cc5e111` |
| **Phase 7** | *(this commit)* | Environment readiness audit, clean-checkout Maven build/package verification, final `README.md`, `docs/AI_WORKFLOW.md`, and `HANDOVER.md` | Pending live Docker/PostgreSQL/OpenAI/browser validation on user machine |

## 2. Agents & Verification Techniques Used

- **Primary Coding Agent:** Antigravity (operating in the local workspace with shell, file editing, web search, and bytecode inspection).
- **API & Schema Verification Against Actual Artifacts:** Rather than guessing Spring AI 1.1.8 APIs, `javap` was run directly against downloaded Maven artifacts (`spring-ai-vector-store-1.1.8.jar`, `spring-ai-model-1.1.8.jar`, `spring-ai-openai-1.1.8.jar`, `spring-ai-pgvector-store-1.1.8.jar`, and `spring-ai-retry-1.1.8.jar`) to verify `PgVectorStore` DDL, `SearchRequest`, `FilterExpressionBuilder`, `ChatResponse`/`Usage`, `ResponseFormat.Type.JSON_OBJECT`, and `RetryUtils` exception translation.
- **Parallel Independent Review Subagents (Phase 6):** Three isolated `research` subagents reviewed the codebase in parallel without shared bias:
  1. **Architecture, Clean Code & Database/RAG Reviewer**
  2. **Security & Frontend Reviewer**
  3. **Test Coverage Reviewer**
- **Claude Code `/insights`:** Not applicable — Claude Code CLI was not used in this environment, so no `/insights` report is claimed or fabricated.

## 3. Notable Defects Caught & Resolved

| Source | Defect | Resolution |
|---|---|---|
| Phase 2 unit tests | `IngestionInProgressException` 409 response lacked RFC 7807 JSON body | Enabled `spring.mvc.problemdetails.enabled=true` |
| Phase 5 unit tests | `Map.of().get(null)` threw `NullPointerException` for `STORY` docs (`parentHnId == null`) | Added null-safe `parentTitle(...)` helper in `EmbeddingIndexer` |
| Phase 6 Security Reviewer | Unbounded `q` query length on `/api/documents/search` (cost/DoS risk) | Enforced `MAX_QUERY_LENGTH = 500` (`400 Bad Request`) |
| Phase 6 Security Reviewer | Missing connect/read HTTP timeouts on Spring AI OpenAI calls | Added `AiHttpConfig` (`10s` connect, `60s` read) |
| Phase 6 Security & Arch Reviewers | No concurrency guard on live `POST /api/reports` | Added `AtomicBoolean` guard (`409 Conflict`, Demo Mode unblocked) |
| Phase 6 Arch Reviewer | Startup race in `ApplicationReadyEvent` `failInterruptedRuns()`, stuck `running` flag on executor rejection, synchronous post-ingestion indexing blocking ingestion/scheduler threads | Switched to `SmartInitializingSingleton`, hardened `try/finally`, added dedicated `indexingExecutor` |
| Phase 6 Security & Arch Reviewers | XML attribute breakout & opening-tag spoofing in `ReportPromptFactory` | Redacted opening & closing `<source>`/`<community_sources>` tags and escaped XML attributes |
| Phase 6 Frontend Reviewer | `refreshPipelineStatus()` immediately cleared `triggerIndexing()` feedback; Markdown export missed 2 metrics, observations, null guards, and `safeHttpUrl` | Fixed state transition tracking (`wasIngestionRunning`) and hardened Markdown export |
| **Human Phase 6 Review** | `EmbeddingIndexer.isProviderWideError` checked `RestClientResponseException` instead of Spring AI's `TransientAiException`/`NonTransientAiException`, and marked healthy documents `FAILED` during provider outages (burning retry attempts) | Inspected `RetryUtils$1` bytecode, handled Spring AI's actual exceptions (keeping `400` on poison-doc isolation), and preserved retry attempts on provider outages (`cc5e111`) |

## 4. Git Commit Strategy & Hygiene

- One meaningful commit per phase (`56ceec6`, `02de733`, `1abeb41`, `a6964ab`, `0594fd1`, `cc5e111`, plus Phase 7).
- Full `git log --all -p` secret scan verified zero API keys, passwords, or private keys in Git history.
- `.env`, `.tools/`, `target/`, and IDE files are excluded via `.gitignore`.

## 5. Remaining Limitations & Honest Validation Boundary

Because Docker, PostgreSQL, and `OPENAI_API_KEY` were unavailable in the development environment, live integration validation (Testcontainers, `docker compose up`, live Algolia/OpenAI calls, real A/B comparison output, and live browser screenshots) remains explicitly unverified until executed on a machine with those prerequisites (see [HANDOVER.md](../HANDOVER.md)).
