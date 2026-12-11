# DigitalOcean Droplet Deployment & Acceptance Guide

This guide covers deploying and validating **CommunityPulse** on an **Ubuntu Linux** DigitalOcean Droplet using Docker Engine, Docker Compose, Java 21, Maven, and an **SSH tunnel** so neither PostgreSQL nor the unauthenticated application is publicly exposed.

---

## 1. Droplet Sizing & Security Prerequisites

- **Recommended Droplet:** Ubuntu 24.04 LTS, 2 vCPU / 4 GB RAM (sufficient for Maven builds, Testcontainers, and `pgvector` HNSW indexing).
- **Firewall (UFW):** Allow only SSH (`22/tcp`). Do **not** open ports `8080` or `5432` publicly. `docker-compose.yml` binds both services strictly to `127.0.0.1`.

```bash
sudo ufw allow OpenSSH
sudo ufw enable
sudo ufw status
```

---

## 2. Install Prerequisites on Ubuntu

```bash
sudo apt-get update
sudo apt-get install -y git curl ca-certificates gnupg openjdk-21-jdk maven

# Install Docker Engine + Docker Compose plugin (official Docker repository)
sudo install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg | sudo gpg --dearmor -o /etc/apt/keyrings/docker.gpg
sudo chmod a+r /etc/apt/keyrings/docker.gpg
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.gpg] \
  https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list > /dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin

# Allow your non-root user to run Docker and Testcontainers without sudo
sudo usermod -aG docker "$USER"
newgrp docker

# Verify toolchain
java -version
mvn -version
docker --version
docker compose version
```

---

## 3. Clone the Private GitHub Repository

Generate a dedicated read-only SSH deploy key on the Droplet (do not copy personal SSH private keys):

```bash
ssh-keygen -t ed25519 -C "communitypulse-droplet" -f ~/.ssh/communitypulse_deploy -N ""
cat ~/.ssh/communitypulse_deploy.pub
```

Add the printed public key under **GitHub Repository → Settings → Deploy keys** (read-only), then clone:

```bash
GIT_SSH_COMMAND="ssh -i ~/.ssh/communitypulse_deploy -o IdentitiesOnly=yes" \
  git clone git@github.com:<owner>/CommunityPulse.git
cd CommunityPulse
```

---

## 4. Run All 97 Automated Tests (Including All 5 Testcontainers Tests)

With Docker Engine running, Testcontainers automatically executes `DocumentRepositoryTest` (3), `VectorRetrievalIntegrationTest` (1), and `ReportComparisonRepositoryTest` (1):

```bash
mvn clean test
```

Expected result:
- **97 tests run, 97 passed, 0 failures, 0 errors, 0 skipped.**
- JaCoCo coverage report generated at `target/site/jacoco/index.html` and `target/site/jacoco/jacoco.csv`.

---

## 5. Configure Environment Variables

Copy `.env.example` to `.env` (git-ignored) and lock down permissions:

```bash
cp .env.example .env
chmod 600 .env
nano .env
```

Set a strong local password for `DB_PASSWORD`:
```env
DB_USERNAME=communitypulse
DB_PASSWORD=<strong-random-password>
# Leave blank first for the Demo Mode startup smoke test, then set your key for Live Mode:
OPENAI_API_KEY=
```

---

## 6. Build, Start, and Verify Infrastructure

### 6a. Demo Mode Startup Smoke Test (Blank `OPENAI_API_KEY=`)
```bash
docker compose up -d --build
docker compose ps
curl -s http://127.0.0.1:8080/actuator/health
```
Confirm `{"status":"UP"}` and `docker compose logs app` shows clean Liquibase execution with zero OpenAI startup errors.

### 6b. Switch to Live Mode
Edit `.env` to add your `OPENAI_API_KEY`, then recreate only the app container (database volume `pgdata` is preserved):

```bash
nano .env
docker compose up -d app
```

### 6c. Verify Liquibase Migrations, Schema, and pgvector
```bash
# Confirm Liquibase applied changesets 001 through 007 (files 001-004)
docker compose exec db psql -U communitypulse -d communitypulse \
  -c "SELECT id, filename, exectype FROM databasechangelog ORDER BY orderexecuted;"

# Confirm pgvector extension and HNSW index on vector_store
docker compose exec db psql -U communitypulse -d communitypulse \
  -c "SELECT extname, extversion FROM pg_extension WHERE extname = 'vector';" \
  -c "\d+ vector_store" \
  -c "\dt"
```

### 6d. Verify Loopback-Only Port Binding
```bash
ss -tlnp | grep -E ':(5432|8080)\b'
```
Confirm both `5432` and `8080` are bound to `127.0.0.1` only (not `0.0.0.0` or `:::`).

---

## 7. Access the Dashboard Securely via SSH Tunnel

From your **local Windows machine** (PowerShell or terminal), open a local port-forwarding tunnel:

```bash
ssh -N -L 8080:127.0.0.1:8080 <droplet-user>@<droplet-ip>
```

Keep that terminal open and open **http://localhost:8080** in your local browser.

---

## 8. Live End-to-End Acceptance Checklist

With the SSH tunnel active and `OPENAI_API_KEY` configured:

1. **Header & Mode:** Confirm the header badge reads **Live Mode**.
2. **Real Hacker News Ingestion & Embeddings:**
   - Click **Run Ingestion** (or `curl -s -X POST http://127.0.0.1:8080/api/ingestion/run`).
   - Wait for ingestion status `SUCCEEDED` (or `PARTIAL` if any comment fetch failed) and verify indexing coverage approaches `100%`.
   - Verify persisted rows and 1536-dim vectors in PostgreSQL:
     ```bash
     docker compose exec db psql -U communitypulse -d communitypulse \
       -c "SELECT type, index_status, count(*) FROM community_document GROUP BY 1, 2;" \
       -c "SELECT count(*), vector_dims(embedding) FROM vector_store GROUP BY 2;"
     ```
3. **Duplicate Prevention:** Click **Run Ingestion** a second time and verify `duplicates > 0` with no duplicate `hn_id` or `content_hash` rows.
4. **Semantic Search:** Submit a query in **Semantic Search** and verify date-filtered results with clickable Hacker News links.
5. **7-Day RAG vs. Baseline Comparison:**
   - Click **Generate Reports** (7 days).
   - Confirm identical model and UTC reporting period on both columns.
   - Review real latency (`ms`), input/output tokens, **Verified Source** vs. **Unverified / Invalid** badges, and actual observations.
6. **Retrieval Analytics:** Verify **Most Frequently Retrieved Discussions** populates with horizontal bars and clickable HN links.
7. **Persistence Across Restart:**
   ```bash
   docker compose restart app
   ```
   Refresh `http://localhost:8080` and confirm the latest persisted comparison reloads automatically via `GET /api/reports/latest`.
8. **Demo Mode & Markdown Export:** Click **Download Markdown** to save a sanitized copy of the real comparison, click **Load Demo Report** to confirm the Demo Mode banner and `N/A` metrics, and capture desktop + mobile screenshots.

---

## 9. Cleanup After Validation

```bash
docker compose down          # stops containers; preserves pgdata volume
# docker compose down -v     # also deletes pgdata volume
rm -f .env                   # remove credentials when decommissioning the Droplet
```
