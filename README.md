# SuperBizAgent — Intelligent OnCall Agent System

> An enterprise-grade AI-powered OnCall assistant and AIOps automation system built with Spring Boot + Spring AI

> Demo copy note: this version adds a public-facing `Demo Mode` with preset incident scenarios and sample telemetry so you can showcase the workflow without wiring up live production systems.

## Public Demo Notice

This repository copy is intended for a hosted public demo.

## Live Demo

Public URL coming soon.

- Hosted demo link: `TBD`
- Suggested platform: Render or Railway with Docker deployment
- Purpose: portfolio-friendly interactive demo with preset incidents and mock telemetry

- The public demo uses sample alerts, mock telemetry, and curated incident scenarios.
- Live production integrations such as real Prometheus queries, live log retrieval, Milvus-backed RAG indexing, and paid AI calls are disabled or reduced in the hosted demo.
- This keeps the demo stable, safe to share publicly, and inexpensive to run.

For the full implementation-oriented version and architecture notes, see the main project repository:

- [SuperBizAgent main repository](https://github.com/luxiaokui1/SuperBizAgent)

## Hosted Demo Deployment

This demo copy is prepared for Docker-based hosting.

- `Dockerfile` packages the Spring Boot demo app
- `render.yaml` provides a simple public web-service definition for Render
- the hosted demo is meant to showcase preset incident workflows, not the full paid production pipeline

Suggested hosting flow:

1. push this demo copy to its own GitHub repository
2. connect that repository to Render or Railway
3. deploy with Docker
4. add the public URL back into this README as `Live Demo`

![Java](https://img.shields.io/badge/Java-17-orange?logo=java)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2.0-brightgreen?logo=springboot)
![Spring AI](https://img.shields.io/badge/Spring%20AI-Alibaba-blue)
![Milvus](https://img.shields.io/badge/Milvus-2.6.10-00BFFF?logo=milvus)
![Docker](https://img.shields.io/badge/Docker-required-blue?logo=docker)
![License](https://img.shields.io/badge/License-MIT-yellow)

---

## What is SuperBizAgent?

SuperBizAgent is an intelligent business agent system with two core modules:

- **RAG Chat** — Upload internal documents and ask questions in natural language. The system retrieves the most relevant content via vector search and generates accurate answers using an LLM.
- **AIOps** — Receive production alerts, automatically query Prometheus metrics and logs, analyze root causes, and generate a structured incident report — all driven by a multi-agent AI pipeline.

---

## Features

- **RAG Q&A** — Vector search + multi-turn conversation + SSE streaming output
- **AIOps Automation** — Multi-agent orchestration (Planner → Executor → Replanner) for alert triage
- **Tool Integration** — Internal doc search, Prometheus alert query, cloud log query, datetime tool
- **Session Management** — Conversation context, history management, auto-cleanup
- **Document Ingestion** — Upload `.txt` / `.md` files and auto-index them into the vector database
- **Web UI** — Clean chat interface with mode switching (Quick / Streaming)
- **Mock Mode** — Run and demo the full system without real Prometheus or CLS accounts

---

## Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                        Browser (Web UI)                         │
│              index.html + app.js  (Chat / AIOps toggle)         │
└──────────────────────────┬──────────────────────────────────────┘
                           │ HTTP / SSE
┌──────────────────────────▼──────────────────────────────────────┐
│                  Spring Boot  (port 9900)                        │
│                                                                  │
│  ┌─────────────────────────────────────────────────────────┐    │
│  │                      Controllers                         │    │
│  │  ChatController   FileUploadController  MilvusCheck      │    │
│  └───────────┬─────────────────┬───────────────────────────┘    │
│              │                 │                                  │
│  ┌───────────▼──────┐  ┌──────▼──────────────────────────┐     │
│  │   RAG  Module    │  │         AIOps  Module            │     │
│  │                  │  │                                  │     │
│  │  ChatService     │  │  AiOpsService                    │     │
│  │  RagService      │  │  ┌─────────────────────────┐    │     │
│  │  VectorSearch    │  │  │  SupervisorAgent         │    │     │
│  │  VectorIndex     │  │  │   ├─ PlannerAgent        │    │     │
│  │  VectorEmbed     │  │  │   └─ ExecutorAgent       │    │     │
│  │  DocChunkSvc     │  │  └─────────────────────────┘    │     │
│  └───────────┬──────┘  └──────┬──────────────────────────┘     │
│              │                 │                                  │
│  ┌───────────▼─────────────────▼──────────────────────────┐    │
│  │                    Agent  Tools                          │    │
│  │  DateTimeTools   InternalDocsTools   QueryMetricsTools  │    │
│  │  QueryLogsTools  (MCP log tools in production)          │    │
│  └──────┬──────────────┬──────────────────┬───────────────┘    │
└─────────┼──────────────┼──────────────────┼────────────────────┘
          │              │                  │
    ┌─────▼──────┐ ┌─────▼──────┐  ┌───────▼──────┐
    │   Milvus   │ │  DeepSeek  │  │  Prometheus  │
    │  Vector DB │ │  LLM API   │  │  / CLS Logs  │
    └────────────┘ └────────────┘  └──────────────┘
```

### Request Flow

**RAG Chat Flow**
```
User question
   → VectorEmbeddingService (DashScope Embedding API)
   → VectorSearchService (Milvus similarity search)
   → RagService (build prompt with retrieved context)
   → DeepSeek LLM (generate answer)
   → SSE stream back to browser
```

**AIOps Flow**
```
Alert triggered
   → SupervisorAgent orchestrates:
       PlannerAgent  → decompose alert, plan steps
       ExecutorAgent → call tools (Prometheus / Logs / Docs)
       PlannerAgent  → analyze results, replan if needed
       ...repeat until FINISH
   → Generate structured Incident Report (Markdown)
   → SSE stream back to browser
```

---

## Tech Stack

| Layer | Technology | Version | Purpose |
|-------|-----------|---------|---------|
| Language | Java | 17 | Core development language |
| Framework | Spring Boot | 3.2.0 | Application framework |
| AI Framework | Spring AI Alibaba | 1.x | Agent / Tool / RAG integration |
| LLM | DeepSeek | deepseek-chat | Language model for reasoning |
| Embedding | DashScope Embedding | text-embedding-v4 | Text → vector conversion |
| Vector DB | Milvus | 2.6.10 | Vector storage and similarity search |
| Frontend | Vanilla JS / HTML / CSS | — | Chat web interface |
| Build | Maven | 3.9+ | Dependency management |
| Container | Docker + Docker Compose | — | Milvus infrastructure |

### Tech Stack Diagram

```
  ┌──────────┐    ┌──────────────────────────────────────┐
  │ Frontend │    │            Spring Boot App            │
  │  HTML    │───▶│  Spring AI Alibaba (Agent Framework) │
  │  JS      │◀───│  ReactAgent / SupervisorAgent        │
  └──────────┘    └──────────┬─────────────┬────────────┘
                             │             │
              ┌──────────────▼──┐    ┌─────▼──────────────┐
              │   DeepSeek API  │    │  DashScope API      │
              │  (LLM / Chat)   │    │  (Text Embedding)   │
              └─────────────────┘    └────────────────────┘
                                            │
                                     ┌──────▼──────┐
                                     │    Milvus   │
                                     │  Vector DB  │
                                     │  (Docker)   │
                                     └─────────────┘
```

---

## Prerequisites

- **Java 17+**
- **Maven 3.9+**
- **Docker & Docker Compose** — for running Milvus
- **DeepSeek API Key** — for the LLM
- **DashScope API Key** — for document embedding (Alibaba Cloud)

---

## Get API Keys

| Service | Purpose | Get Key |
|---------|---------|---------|
| **DeepSeek** | LLM (chat & reasoning) | [platform.deepseek.com](https://platform.deepseek.com/) |
| **DashScope** | Text embedding (document vectorization) | [dashscope.console.aliyun.com](https://dashscope.console.aliyun.com/) |

> Both services offer free trial credits. DeepSeek's `deepseek-chat` model is very cost-effective for AIOps use cases.

---

## Configuration

### 1. Set Environment Variables

```bash
# Linux / macOS
export DEEPSEEK_API_KEY=sk-your-deepseek-key-here
export DASHSCOPE_API_KEY=sk-your-dashscope-key-here

# Windows (PowerShell)
$env:DEEPSEEK_API_KEY="sk-your-deepseek-key-here"
$env:DASHSCOPE_API_KEY="sk-your-dashscope-key-here"
```

### 2. application.yml (key settings)

```yaml
# DeepSeek LLM (reads from env var, fallback to placeholder)
spring:
  ai:
    dashscope:
      api-key: ${DEEPSEEK_API_KEY:your-deepseek-api-key-here}

# DashScope Embedding
dashscope:
  api:
    key: ${DASHSCOPE_API_KEY:your-dashscope-api-key-here}

# RAG settings
rag:
  top-k: 3
  model: "deepseek-chat"

# Mock mode (no real Prometheus/CLS needed for demo)
prometheus:
  mock-enabled: true
cls:
  mock-enabled: true
```

> Set `mock-enabled: false` when connecting to real Prometheus or Tencent Cloud CLS.

---

## Quick Start

### Step 1 — Start Milvus (Vector Database)

```bash
docker-compose -f vector-database.yml up -d
```

Wait ~10 seconds for Milvus to become healthy:
```bash
docker ps --filter "name=milvus"
```

### Step 2 — Set API Keys (see above)

### Step 3 — Build and Run

```bash
mvn clean package -DskipTests
mvn spring-boot:run
```

### Step 4 — Upload Knowledge Base Documents

```bash
# Upload all AIOps runbooks
make upload

# Or upload a single file
curl -X POST http://localhost:9900/api/upload \
  -F "file=@aiops-docs/cpu_high_usage.md"
```

### One-liner (if you have Make)

```bash
make init   # starts Milvus + Spring Boot + uploads all docs
```

### Step 5 — Open the Web UI

```
http://localhost:9900
```

---

## API Reference

### Chat (non-streaming)

```bash
POST /api/chat
Content-Type: application/json

{
  "Id": "session-001",
  "Question": "What is a vector database?"
}
```

### Chat (streaming — recommended)

```bash
POST /api/chat_stream
Content-Type: application/json

{
  "Id": "session-001",
  "Question": "What should I do when CPU usage is high?"
}
```

Returns Server-Sent Events (SSE) for real-time streaming output.

### AIOps Alert Analysis

```bash
POST /api/ai_ops
```

Automatically runs the full multi-agent alert analysis pipeline and streams back the incident report.

### Session Management

```bash
POST /api/chat/clear          # Clear session history
GET  /api/chat/session/{id}   # Get session info
```

### Document Upload

```bash
POST /api/upload              # Upload .txt or .md file
GET  /milvus/health           # Check Milvus connection
```

---

## Project Structure

```
SuperBizAgent/
├── src/main/java/org/example/
│   ├── controller/
│   │   ├── ChatController.java         # Main API endpoints
│   │   ├── FileUploadController.java   # Document upload
│   │   └── MilvusCheckController.java  # Health check
│   ├── service/
│   │   ├── ChatService.java            # ReactAgent orchestration
│   │   ├── AiOpsService.java           # Multi-agent AIOps pipeline
│   │   ├── RagService.java             # RAG query logic
│   │   ├── VectorEmbeddingService.java # Text → vector
│   │   ├── VectorSearchService.java    # Milvus search
│   │   ├── VectorIndexService.java     # Document indexing
│   │   └── DocumentChunkService.java   # Document chunking
│   ├── agent/tool/
│   │   ├── DateTimeTools.java          # Get current time
│   │   ├── InternalDocsTools.java      # RAG document search
│   │   ├── QueryMetricsTools.java      # Prometheus alert query
│   │   └── QueryLogsTools.java         # Cloud log query (mock)
│   └── config/                         # Spring configuration beans
├── src/main/resources/
│   ├── static/                         # Web UI (HTML/JS/CSS)
│   └── application.yml                 # Application config
├── aiops-docs/                         # Sample runbook documents
│   ├── cpu_high_usage.md
│   ├── memory_high_usage.md
│   ├── disk_high_usage.md
│   ├── service_unavailable.md
│   └── slow_response.md
├── vector-database.yml                 # Docker Compose for Milvus
└── Makefile                            # Automation commands
```

---

## Demo

### Chat Mode
Ask questions about your uploaded internal documents:
```
Q: What should I do when the CPU usage alert fires?
A: Based on the runbook, here are the steps: ...
```

### AIOps Mode
Click "AI Ops" in the UI — the system will:
1. Query active Prometheus alerts
2. Fetch relevant logs from each affected service
3. Search the internal runbook knowledge base
4. Generate a full incident report with root cause analysis and recommended actions

---

## Why It Can Automatically Reason and Act

SuperBizAgent works because it combines multiple AI system patterns into one controlled workflow instead of relying on a single one-shot model response.

- **RAG** grounds the model with internal runbooks, SOPs, and architecture docs
- **ReAct** lets the agent reason step by step and decide what to check next
- **Multi-Agent Orchestration** separates planning, execution, retrieval, and analysis responsibilities
- **Tool Calling / MCP-style Integration** allows the agent to query metrics, logs, and internal knowledge with structured inputs and outputs
- **Memory + SSE Streaming** support multi-turn investigations and real-time operator feedback

In practice, the agent does not guess root causes directly. It gathers evidence from documents, Prometheus alerts, and logs, correlates those signals, and then generates a structured diagnosis with recommended next actions.

### Example

For an alert like `payment-service 5xx spike`, the system can:

1. retrieve relevant runbooks from the knowledge base
2. query metrics such as error rate, latency, CPU, and saturation
3. inspect logs for timeout or exception patterns
4. compare the observed signals against known incident patterns
5. produce a root-cause hypothesis, remediation plan, and incident summary

---

## Additional Documentation

- [Detailed design and implementation notes](docs/oncall-automation-agent-explained.md)

This document explains:

- what the system does end to end
- why it can automatically reason, call tools, and generate operational guidance
- how RAG, ReAct, multi-agent orchestration, and MCP-style tool integrations work together
- how ticket preprocessing and evidence-based remediation planning are implemented

---

## License

MIT License — see [LICENSE](LICENSE) for details.

---

**Author**: LUXIAOKUI
**Version**: v1.0.0
