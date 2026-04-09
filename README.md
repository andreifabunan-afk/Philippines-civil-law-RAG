# Abogado AI — Philippine Civil Law RAG Chatbot

A full-stack legal AI assistant that answers queries grounded in the **Civil Code of the Philippines** (2,270 articles) using Retrieval-Augmented Generation (RAG).

---

## Features

- **Agentic RAG** — the LLM autonomously decides which tools to call (`semantic_search`, `keyword_search`, `get_article`) before answering
- **Per-article chunking** — each of the 2,270 Civil Code articles is stored as a discrete vector with article number metadata for precise lookup
- **Two-stage reranking** — NVIDIA's `rerank-qa-mistral-4b` filters out loosely related chunks before passing context to the LLM
- **Multi-Model Debate Mode** — runs 4 LLMs in parallel (Llama-70B, Mixtral-8x7B, Gemma-9B, Llama-8B), each analyzing from a different perspective, then a judge model synthesizes the final answer
- **Admin-only document upload** — protected by an API key; regular users can only chat
- **Chunk browser** — view all stored articles at `/chunks.html`

---

## Tech Stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 3.3, Spring AI |
| Frontend | React, Vite |
| Database | PostgreSQL + PGVector (Docker) |
| Embeddings | NVIDIA `nv-embedqa-e5-v5` |
| LLM | NVIDIA NIM (`meta/llama-3.1-8b-instruct` and others) |
| Reranker | NVIDIA `rerank-qa-mistral-4b` |

---

## Prerequisites

- Java 21+
- Maven 3.9+
- Docker Desktop
- Node.js 18+ (for frontend development only)
- NVIDIA NIM API key — get one free at [build.nvidia.com](https://build.nvidia.com)

---

## Setup

### 1. Configure `application.properties`

Edit `src/main/resources/application.properties`:

```properties
spring.ai.openai.api-key=YOUR_NVIDIA_API_KEY_HERE
app.admin.api-key=YOUR_ADMIN_KEY_HERE
```

### 2. Start the database

```bash
docker run -d --name civil-law-db \
  -e POSTGRES_USER=civillaw \
  -e POSTGRES_PASSWORD=civillaw \
  -e POSTGRES_DB=civil_law_db \
  -p 5433:5432 \
  pgvector/pgvector:pg16
```

### 3. Run the app

Double-click `start.bat` (Windows), or run:

```bash
mvn spring-boot:run
```

Open **http://localhost:8081**

---

## Upload the Civil Code PDF

Once the app is running, upload your Civil Code PDF via:

```powershell
$filePath = "path\to\Philippine Civil Code.pdf"
# ... (see start.bat for full upload script)
```

Or use any HTTP client with:
- `POST http://localhost:8081/api/documents/upload`
- Header: `X-Admin-Key: YOUR_ADMIN_KEY_HERE`
- Body: multipart form with `file` field

Ingestion takes ~20 minutes for 2,270 articles.

---

## Usage

### Standard Mode
Ask any civil law question in the chat. The agent retrieves relevant articles and answers.

### Debate Mode
Toggle **⚖️ Debate Mode** to run the question through 4 LLMs simultaneously. Each model analyzes from a different perspective, and a judge model synthesizes the best answer. Takes ~30 seconds.

### Browse Chunks
Visit **http://localhost:8081/chunks.html** to browse all stored articles and verify coverage.

---

## Project Structure

```
rag-civil-law/
├── frontend/                  # React + Vite frontend
├── src/main/java/com/civillaw/rag/
│   ├── config/                # Auth filter, ChatClient config
│   ├── controller/            # REST endpoints
│   ├── embedding/             # Custom NVIDIA embedding model
│   ├── model/                 # Request/response DTOs
│   └── service/
│       ├── DocumentIngestionService.java   # PDF parsing + per-article chunking
│       ├── LegalQueryService.java          # Agentic RAG loop
│       ├── LegalSearchTools.java           # semantic/keyword/article tools
│       ├── LegalDebateService.java         # Multi-model debate panel
│       └── NvidiaRerankingService.java     # Two-stage reranking
└── src/main/resources/
    ├── application.properties
    └── static/                # Built frontend + chunks viewer
```

---

## Notes

- The app uses port **8081** by default (configurable in `application.properties`)
- The database runs on port **5433** to avoid conflicts with other PostgreSQL instances
- API keys are never stored in the database — only in `application.properties` (not committed)
