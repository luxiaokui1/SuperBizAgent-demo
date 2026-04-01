# OnCall Automation Agent: Principles, Capabilities, and Implementation

## 1. What This System Does

The OnCall Automation Agent is an AI-assisted incident response system for engineering on-call workflows. Its goal is to help engineers handle alerts faster by combining internal knowledge retrieval, real-time telemetry access, multi-step reasoning, and structured action planning.

In practice, the system can:

- analyze incoming alerts and user questions
- retrieve relevant internal SOPs, runbooks, and architecture docs
- query live telemetry from Prometheus, logs, MySQL, and web search tools
- reason through possible root causes step by step
- generate remediation suggestions and troubleshooting plans
- draft structured ticket summaries for handoff or escalation

## 2. Core User Scenarios

Typical use cases include:

- alert triage when a service shows high latency, 5xx spikes, or resource saturation
- root-cause analysis support using metrics, logs, and knowledge documents
- troubleshooting guidance for engineers during active incidents
- ticket preprocessing for Jira, ServiceNow, PagerDuty, or internal workflows
- real-time Q&A about internal systems, error codes, and recovery procedures

## 3. Why It Can "Automatically Reason"

The system is not using magic or hardcoded one-shot answers. It works because several components are combined into one agent workflow:

- `LLM`: interprets the request, evaluates evidence, and decides the next action
- `RAG`: injects internal company knowledge the base model does not know
- `Tool Calling`: lets the model request real queries against telemetry systems
- `Workflow Orchestration`: runs iterative loops such as Think -> Act -> Observe -> Replan
- `Memory`: keeps multi-turn context so the agent can continue investigations coherently

This means the system does not simply answer from memory. It gathers evidence, compares signals, checks knowledge, and then produces a structured conclusion.

## 4. How the Main Concepts Work Together

### RAG

RAG supplies internal knowledge that is not part of the base model's training data, such as:

- runbooks and SOPs
- service architecture documents
- incident postmortems
- internal error code explanations
- operational playbooks

Implementation pattern:

1. ingest internal documents
2. chunk and embed content
3. build a vector index
4. retrieve Top-K relevant chunks at runtime
5. pass those chunks into the model prompt as grounding context

### ReAct

ReAct allows the agent to reason through incidents in multiple steps rather than answering in one pass.

Typical loop:

1. think about the next best action
2. call one tool
3. read the result
4. decide whether to continue, branch, or conclude

Example:

1. confirm whether error rate is truly rising
2. query Prometheus
3. if elevated, inspect latency and dependency behavior
4. search logs for timeout or exception patterns
5. check MySQL for connection saturation or slow queries
6. summarize probable root cause and recommended actions

### Multi-Agent

Instead of forcing one agent to do everything, the system can separate responsibilities into specialist roles.

Example agent split:

- `Knowledge Agent`: retrieves internal docs via RAG
- `Telemetry Agent`: queries Prometheus, logs, MySQL, and web tools
- `Reasoning Agent`: synthesizes evidence and ranks root-cause hypotheses
- `Planning Agent`: produces troubleshooting and remediation steps
- `Ticket Agent`: formats structured summaries for incident handoff

This separation improves modularity, controllability, and prompt quality.

### MCP

MCP standardizes how the agent accesses external tools.

Instead of teaching the model vendor-specific APIs directly, MCP exposes tools with:

- a name
- a description
- input parameters
- output schema

That lets the LLM choose the right tool at runtime while the application executes the actual query safely on the backend.

## 5. End-to-End Incident Workflow

When an alert or question arrives, the system typically follows this pipeline:

1. parse the incident context
2. identify affected service, symptoms, severity, and time window
3. retrieve internal knowledge with RAG
4. query live telemetry through MCP-connected tools
5. run ReAct-style iterative reasoning
6. produce a root-cause hypothesis with supporting evidence
7. generate remediation steps and next actions
8. optionally create a standardized ticket summary

## 6. Example of Evidence-Based Reasoning

Suppose the system receives: `payment-service 5xx spike`.

It may collect:

- Prometheus: error rate increased from 1% to 18%
- Prometheus: P95 latency sharply increased
- MySQL: connection usage above 95%
- logs: repeated `connection timeout` messages
- RAG documents: internal SOP says connection pool exhaustion causes this pattern

From there, the agent can infer:

- likely cause: database connection pool exhaustion
- confidence: high because multiple signals agree
- recommended actions:
  - inspect slow queries or connection leaks
  - scale service instances or adjust pool limits
  - consider rollback if issue started after deployment
  - monitor error rate and latency during recovery

The key point is that the conclusion is grounded in correlated evidence, not in unsupported guessing.

## 7. How Ticket Preprocessing Works

The system can transform messy user input into structured operational records.

For example, from:

`Payment service is failing and timing out.`

It can produce:

- title: `[P1] payment-service 5xx spike and timeout`
- service: `payment-service`
- impact: payment requests failing
- observed signals: 5xx increase, latency increase, connection timeout logs
- suspected root cause: DB connection saturation
- suggested owner: backend or DBA team
- next actions: inspect slow queries, review deployment, monitor recovery

This reduces manual triage overhead and improves handoff quality.

## 8. Functional Architecture

At a high level, the system can be implemented with these layers:

- `API Layer`: receives chat requests, alerts, and ticket events
- `Session/Memory Layer`: maintains user context and investigation history
- `Agent Orchestrator`: routes tasks among ReAct and planner agents
- `RAG Service`: handles document ingestion, embedding, indexing, and retrieval
- `Tool Gateway / MCP Layer`: exposes Prometheus, logs, MySQL, and web tools
- `Streaming Layer`: sends partial responses over SSE for real-time UX
- `Persistence Layer`: stores chat history, investigation traces, and retrieval metadata

## 9. Implementation Details by Capability

### 9.1 RAG Pipeline

Implementation details may include:

- document loaders for PDFs, Markdown, wikis, or internal exports
- chunking by heading, paragraph, or token length
- embedding generation for each chunk
- vector store indexing
- retrieval tuning with Top-K and reranking
- prompt assembly with citations or source snippets

The reported retrieval accuracy improvement comes from tuning chunk size, overlap, filtering, and Top-K retrieval behavior.

### 9.2 ReAct Chat Agent

The ReAct chat agent usually includes:

- system prompts that define tool usage and output format
- conversation memory across multiple turns
- tool invocation parsing and execution
- iterative reasoning loops until stop criteria are met
- SSE token streaming so users see responses in real time

This makes the interaction suitable for live incident support rather than static Q&A.

### 9.3 Planning Agent

The planning agent can follow a Plan -> Execute -> Replan cycle:

1. propose an investigation plan
2. execute one or more tool-backed checks
3. evaluate whether the plan is still valid
4. replan based on new observations
5. output actionable remediation steps

This is useful when incidents are ambiguous and the next step depends on live evidence.

### 9.4 Tool Integrations

The backend integrates tools such as:

- `Prometheus` for metrics like error rate, latency, CPU, memory, and saturation
- `Log search` for exception patterns, stack traces, and error bursts
- `MySQL` for dependency health, connection pressure, and query diagnostics
- `Web query` for external references or supporting operational context

The LLM does not directly access these systems. It selects a tool and arguments; the application executes the request and returns the observation to the model.

### 9.5 SSE Streaming

SSE supports a better operator experience by:

- returning intermediate tokens progressively
- streaming tool-progress updates
- showing partial reasoning or action status
- reducing perceived latency during longer investigations

### 9.6 Multi-Turn Memory

Memory is important because incidents often unfold over several turns.

The system can preserve:

- previously checked services
- retrieved documents
- telemetry already queried
- user-provided business context
- prior hypotheses and rejected hypotheses

This prevents repeated work and enables more coherent follow-up answers.

## 10. Safety and Reliability Controls

To make the system operationally useful, guardrails are important:

- restrict tool permissions by role
- validate tool arguments before execution
- require confirmation for high-risk actions
- surface evidence and confidence, not only conclusions
- log intermediate steps for traceability
- keep human-in-the-loop for final production changes

In other words, the system should automate diagnosis support and planning, not silently execute risky production changes.

## 11. Business Impact

This architecture helps reduce on-call burden by:

- shortening mean time to identify likely root causes
- improving consistency of incident triage
- reducing time spent searching internal documentation manually
- making handoff tickets more structured and complete
- helping engineers move from alert to action faster

## 12. Resume-Friendly Summary

This project can be summarized as:

Built an AI-powered OnCall support system that combines RAG, ReAct reasoning, multi-agent orchestration, and MCP-based tool calling to analyze alerts, retrieve internal knowledge, query live telemetry, generate remediation plans, and draft structured incident tickets.
