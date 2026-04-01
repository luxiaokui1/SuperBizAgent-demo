package org.example.controller;

import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.streaming.OutputType;
import com.alibaba.cloud.ai.graph.streaming.StreamingOutput;
import lombok.Getter;
import lombok.Setter;
import org.example.service.AiOpsService;
import org.example.service.ChatService;
import org.example.service.DemoScenarioService;
import org.springframework.ai.chat.model.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Unified API controller
 * Adapts to frontend interface requirements
 */
@RestController
@RequestMapping("/api")
public class ChatController {

    private static final Logger logger = LoggerFactory.getLogger(ChatController.class);

    @Autowired(required = false)
    private AiOpsService aiOpsService;

    @Autowired(required = false)
    private ChatService chatService;

    @Autowired
    private DemoScenarioService demoScenarioService;

    @Autowired(required = false)
    private ToolCallbackProvider tools;

    @Value("${app.demo-mode:false}")
    private boolean demoMode;

    private final ExecutorService executor = Executors.newCachedThreadPool();

    // Store session information
    private final Map<String, SessionInfo> sessions = new ConcurrentHashMap<>();

    // Maximum history message window size (counted in pairs: user message + AI reply = 1 pair)
    private static final int MAX_WINDOW_SIZE = 6;

    /**
     * Regular chat endpoint (supports tool calls)
     * Same logic as /chat_react, but returns the complete result directly instead of streaming
     */
    @PostMapping("/chat")
    public ResponseEntity<ApiResponse<ChatResponse>> chat(@RequestBody ChatRequest request) {
        try {
            if (demoMode && chatService == null) {
                return ResponseEntity.ok(ApiResponse.success(ChatResponse.error(
                    "Public demo mode only exposes preset incident scenarios. Live chat, file upload, and paid knowledge retrieval are disabled to control cost and keep the demo stable."
                )));
            }
            logger.info("Received chat request - SessionId: {}, Question: {}", request.getId(), request.getQuestion());

            // Parameter validation
            if (request.getQuestion() == null || request.getQuestion().trim().isEmpty()) {
                logger.warn("Question content is empty");
                return ResponseEntity.ok(ApiResponse.success(ChatResponse.error("Question content cannot be empty")));
            }

            // Get or create session
            SessionInfo session = getOrCreateSession(request.getId());

            // Get message history
            List<Map<String, String>> history = session.getHistory();
            logger.info("Session history message pair count: {}", history.size() / 2);

            // Create ChatModel
            ChatModel chatModel = chatService.createStandardChatModel();

            // Log available tools
            chatService.logAvailableTools();

            logger.info("Starting ReactAgent conversation (supports automatic tool calls)");

            // Build system prompt (including history)
            String systemPrompt = chatService.buildSystemPrompt(history);

            // Create ReactAgent
            ReactAgent agent = chatService.createReactAgent(chatModel, systemPrompt);

            // Execute conversation
            String fullAnswer = chatService.executeChat(agent, request.getQuestion());

            // Update session history
            session.addMessage(request.getQuestion(), fullAnswer);
            logger.info("Session history updated - SessionId: {}, current message pair count: {}",
                request.getId(), session.getMessagePairCount());

            return ResponseEntity.ok(ApiResponse.success(ChatResponse.success(fullAnswer)));

        } catch (Exception e) {
            logger.error("Conversation failed", e);
            return ResponseEntity.ok(ApiResponse.success(ChatResponse.error(e.getMessage())));
        }
    }

    /**
     * Clear session history
     */
    @PostMapping("/chat/clear")
    public ResponseEntity<ApiResponse<String>> clearChatHistory(@RequestBody ClearRequest request) {
        try {
            logger.info("Received clear session history request - SessionId: {}", request.getId());

            if (request.getId() == null || request.getId().isEmpty()) {
                return ResponseEntity.ok(ApiResponse.error("Session ID cannot be empty"));
            }

            SessionInfo session = sessions.get(request.getId());
            if (session != null) {
                session.clearHistory();
                return ResponseEntity.ok(ApiResponse.success("Session history cleared"));
            } else {
                return ResponseEntity.ok(ApiResponse.error("Session does not exist"));
            }

        } catch (Exception e) {
            logger.error("Failed to clear session history", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    /**
     * ReactAgent streaming chat endpoint (SSE mode, supports multi-turn conversation,
     * automatic tool calls such as getting current time, querying logs, alerts, etc.)
     * Supports session management, retains conversation history
     */
    @PostMapping(value = "/chat_stream", produces = "text/event-stream;charset=UTF-8")
    public SseEmitter chatStream(@RequestBody ChatRequest request) {
        SseEmitter emitter = new SseEmitter(300000L); // 5-minute timeout

        if (demoMode && chatService == null) {
            try {
                emitter.send(SseEmitter.event().name("message").data(SseMessage.error(
                    "Public demo mode only supports preset OnCall scenarios. Live streaming chat is disabled in the hosted demo."
                ), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
            return emitter;
        }

        // Parameter validation
        if (request.getQuestion() == null || request.getQuestion().trim().isEmpty()) {
            logger.warn("Question content is empty");
            try {
                emitter.send(SseEmitter.event().name("message").data(SseMessage.error("Question content cannot be empty"), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
            return emitter;
        }

        executor.execute(() -> {
            try {
                logger.info("Received ReactAgent chat request - SessionId: {}, Question: {}", request.getId(), request.getQuestion());

                // Get or create session
                SessionInfo session = getOrCreateSession(request.getId());

                // Get message history
                List<Map<String, String>> history = session.getHistory();
                logger.info("ReactAgent session history message pair count: {}", history.size() / 2);

                // Create ChatModel
                ChatModel chatModel = chatService.createStandardChatModel();

                // Log available tools
                chatService.logAvailableTools();

                logger.info("Starting ReactAgent streaming conversation (supports automatic tool calls)");

                // Build system prompt (including history)
                String systemPrompt = chatService.buildSystemPrompt(history);

                // Create ReactAgent
                ReactAgent agent = chatService.createReactAgent(chatModel, systemPrompt);

                // Used to accumulate the complete answer
                StringBuilder fullAnswerBuilder = new StringBuilder();

                // Use agent.stream() for streaming conversation
                Flux<NodeOutput> stream = agent.stream(request.getQuestion());

                stream.subscribe(
                    output -> {
                        try {
                            // Check if this is a StreamingOutput type
                            if (output instanceof StreamingOutput streamingOutput) {
                                OutputType type = streamingOutput.getOutputType();

                                // Handle streaming output from model inference
                                if (type == OutputType.AGENT_MODEL_STREAMING) {
                                    // Streaming incremental content, display progressively
                                    String chunk = streamingOutput.message().getText();
                                    if (chunk != null && !chunk.isEmpty()) {
                                        fullAnswerBuilder.append(chunk);

                                        // Send to frontend in real time
                                        emitter.send(SseEmitter.event()
                                                .name("message")
                                                .data(SseMessage.content(chunk), MediaType.APPLICATION_JSON));

                                        logger.info("Sending streaming content: {}", chunk);
                                    }
                                } else if (type == OutputType.AGENT_MODEL_FINISHED) {
                                    // Model inference completed
                                    logger.info("Model output completed");
                                } else if (type == OutputType.AGENT_TOOL_FINISHED) {
                                    // Tool call completed
                                    logger.info("Tool call completed: {}", output.node());
                                } else if (type == OutputType.AGENT_HOOK_FINISHED) {
                                    // Hook execution completed
                                    logger.debug("Hook execution completed: {}", output.node());
                                }
                            }
                        } catch (IOException e) {
                            logger.error("Failed to send streaming message", e);
                            throw new RuntimeException(e);
                        }
                    },
                    error -> {
                        // Error handling
                        logger.error("ReactAgent streaming conversation failed", error);
                        try {
                            emitter.send(SseEmitter.event()
                                    .name("message")
                                    .data(SseMessage.error(error.getMessage()), MediaType.APPLICATION_JSON));
                        } catch (IOException ex) {
                            logger.error("Failed to send error message", ex);
                        }
                        emitter.completeWithError(error);
                    },
                    () -> {
                        // Completion handling
                        try {
                            String fullAnswer = fullAnswerBuilder.toString();
                            logger.info("ReactAgent streaming conversation completed - SessionId: {}, answer length: {}",
                                request.getId(), fullAnswer.length());

                            // Update session history
                            session.addMessage(request.getQuestion(), fullAnswer);
                            logger.info("Session history updated - SessionId: {}, current message pair count: {}",
                                request.getId(), session.getMessagePairCount());

                            // Send completion marker
                            emitter.send(SseEmitter.event()
                                    .name("message")
                                    .data(SseMessage.done(), MediaType.APPLICATION_JSON));
                            emitter.complete();
                        } catch (IOException e) {
                            logger.error("Failed to send completion message", e);
                            emitter.completeWithError(e);
                        }
                    }
                );

            } catch (Exception e) {
                logger.error("ReactAgent conversation initialization failed", e);
                try {
                    emitter.send(SseEmitter.event()
                            .name("message")
                            .data(SseMessage.error(e.getMessage()), MediaType.APPLICATION_JSON));
                } catch (IOException ex) {
                    logger.error("Failed to send error message", ex);
                }
                emitter.completeWithError(e);
            }
        });

        return emitter;
    }

    /**
     * AI Ops endpoint (SSE streaming mode) - automatically analyzes alerts and generates operations reports
     * No user input required; automatically executes the alert analysis workflow
     */
    @PostMapping(value = "/ai_ops", produces = "text/event-stream;charset=UTF-8")
    public SseEmitter aiOps() {
        SseEmitter emitter = new SseEmitter(600000L); // 10-minute timeout (alert analysis may be slow)

        if (demoMode && aiOpsService == null) {
            try {
                emitter.send(SseEmitter.event().name("message").data(SseMessage.error(
                    "Public demo mode uses curated scenarios instead of the full live AIOps pipeline. Please use the demo scenario buttons on the home page."
                ), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
            return emitter;
        }

        executor.execute(() -> {
            try {
                logger.info("Received AI Ops request - starting multi-agent collaboration workflow");

                ChatModel chatModel = chatService.createChatModel(0.3, 8000, 0.9);

                ToolCallback[] toolCallbacks = tools.getToolCallbacks();

                emitter.send(SseEmitter.event().name("message").data(SseMessage.content("Reading alerts and decomposing tasks...\n")));

                // Invoke AiOpsService to execute the analysis workflow
                Optional<OverAllState> overAllStateOptional = aiOpsService.executeAiOpsAnalysis(chatModel, toolCallbacks);

                if (overAllStateOptional.isEmpty()) {
                    emitter.send(SseEmitter.event().name("message")
                            .data(SseMessage.error("Multi-agent orchestration returned no valid result"), MediaType.APPLICATION_JSON));
                    emitter.complete();
                    return;
                }

                OverAllState state = overAllStateOptional.get();
                logger.info("AI Ops orchestration complete, extracting final report...");

                // Extract final report
                Optional<String> finalReportOptional = aiOpsService.extractFinalReport(state);

                // Output the final report
                if (finalReportOptional.isPresent()) {
                    String finalReportText = finalReportOptional.get();
                    logger.info("Extracted Planner final report, length: {}", finalReportText.length());

                    // Send separator line
                    emitter.send(SseEmitter.event().name("message")
                            .data(SseMessage.content("\n\n" + "=".repeat(60) + "\n"), MediaType.APPLICATION_JSON));

                    // Send the complete alert analysis report
                    emitter.send(SseEmitter.event().name("message")
                            .data(SseMessage.content("📋 **Alert Analysis Report**\n\n"), MediaType.APPLICATION_JSON));

                    int chunkSize = 50;
                    for (int i = 0; i < finalReportText.length(); i += chunkSize) {
                        int end = Math.min(i + chunkSize, finalReportText.length());
                        String chunk = finalReportText.substring(i, end);

                        emitter.send(SseEmitter.event().name("message")
                                .data(SseMessage.content(chunk), MediaType.APPLICATION_JSON));
                    }

                    // Send closing separator line
                    emitter.send(SseEmitter.event().name("message")
                            .data(SseMessage.content("\n" + "=".repeat(60) + "\n\n"), MediaType.APPLICATION_JSON));

                    logger.info("Final report output complete");
                } else {
                    logger.warn("Failed to extract Planner final report");
                    emitter.send(SseEmitter.event().name("message")
                            .data(SseMessage.content("⚠️ Multi-agent workflow completed, but final report could not be generated."), MediaType.APPLICATION_JSON));
                }

                emitter.send(SseEmitter.event().name("message").data(SseMessage.done(), MediaType.APPLICATION_JSON));
                emitter.complete();
                logger.info("AI Ops multi-agent orchestration complete");

            } catch (Exception e) {
                logger.error("AI Ops multi-agent collaboration failed", e);
                try {
                    emitter.send(SseEmitter.event().name("message")
                            .data(SseMessage.error("AI Ops workflow failed: " + e.getMessage()), MediaType.APPLICATION_JSON));
                } catch (IOException ex) {
                    logger.error("Failed to send error message", ex);
                }
                emitter.completeWithError(e);
            }
        });

        return emitter;
    }

    @GetMapping("/demo/status")
    public ResponseEntity<ApiResponse<Map<String, Object>>> demoStatus() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("demoMode", demoMode);
        payload.put("scenarios", demoScenarioService.getScenarios().values().stream()
            .map(s -> Map.of("id", s.id(), "title", s.title(), "summary", s.summary()))
            .toList());
        return ResponseEntity.ok(ApiResponse.success(payload));
    }

    @PostMapping(value = "/demo/ai_ops/{scenarioId}", produces = "text/event-stream;charset=UTF-8")
    public SseEmitter demoAiOps(@PathVariable String scenarioId) {
        SseEmitter emitter = new SseEmitter(120000L);

        executor.execute(() -> {
            try {
                DemoScenarioService.DemoScenario scenario = demoScenarioService.getScenario(scenarioId);

                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.content("Demo Mode active. Loading scenario: " + scenario.title() + "\n\n"), MediaType.APPLICATION_JSON));

                Thread.sleep(250);
                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.content("Collecting sample metrics...\n"), MediaType.APPLICATION_JSON));
                Thread.sleep(250);
                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.content("- " + String.join("\n- ", scenario.metrics()) + "\n\n"), MediaType.APPLICATION_JSON));

                Thread.sleep(250);
                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.content("Inspecting sample logs...\n"), MediaType.APPLICATION_JSON));
                Thread.sleep(250);
                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.content("- " + String.join("\n- ", scenario.logs()) + "\n\n"), MediaType.APPLICATION_JSON));

                Thread.sleep(250);
                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.content("Reviewing runbook guidance...\n"), MediaType.APPLICATION_JSON));
                Thread.sleep(250);
                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.content("- " + String.join("\n- ", scenario.runbookNotes()) + "\n\n"), MediaType.APPLICATION_JSON));

                for (String chunk : splitForStreaming(scenario.report(), 180)) {
                    emitter.send(SseEmitter.event().name("message")
                        .data(SseMessage.content(chunk), MediaType.APPLICATION_JSON));
                    Thread.sleep(120);
                }

                emitter.send(SseEmitter.event().name("message")
                    .data(SseMessage.done(), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (Exception e) {
                logger.error("Demo AI Ops failed", e);
                try {
                    emitter.send(SseEmitter.event().name("message")
                        .data(SseMessage.error("Demo scenario failed: " + e.getMessage()), MediaType.APPLICATION_JSON));
                } catch (IOException ignored) {
                }
                emitter.completeWithError(e);
            }
        });

        return emitter;
    }


    /**
     * Get session information
     */
    @GetMapping("/chat/session/{sessionId}")
    public ResponseEntity<ApiResponse<SessionInfoResponse>> getSessionInfo(@PathVariable String sessionId) {
        try {
            logger.info("Received get session info request - SessionId: {}", sessionId);

            SessionInfo session = sessions.get(sessionId);
            if (session != null) {
                SessionInfoResponse response = new SessionInfoResponse();
                response.setSessionId(sessionId);
                response.setMessagePairCount(session.getMessagePairCount());
                response.setCreateTime(session.createTime);
                return ResponseEntity.ok(ApiResponse.success(response));
            } else {
                return ResponseEntity.ok(ApiResponse.error("Session does not exist"));
            }

        } catch (Exception e) {
            logger.error("Failed to get session info", e);
            return ResponseEntity.ok(ApiResponse.error(e.getMessage()));
        }
    }

    // ==================== Helper Methods ====================

    private SessionInfo getOrCreateSession(String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) {
            sessionId = UUID.randomUUID().toString();
        }
        return sessions.computeIfAbsent(sessionId, SessionInfo::new);
    }

    private List<String> splitForStreaming(String text, int chunkSize) {
        List<String> chunks = new ArrayList<>();
        for (int i = 0; i < text.length(); i += chunkSize) {
            chunks.add(text.substring(i, Math.min(i + chunkSize, text.length())));
        }
        return chunks;
    }

    // ==================== Inner Classes ====================

    /**
     * Session information
     * Manages the message history for a single session with automatic cleanup and thread safety
     */
    private static class SessionInfo {
        private final String sessionId;
        // Store history message pairs: [{"role": "user", "content": "..."}, {"role": "assistant", "content": "..."}]
        private final List<Map<String, String>> messageHistory;
        private final long createTime;
        private final ReentrantLock lock;

        public SessionInfo(String sessionId) {
            this.sessionId = sessionId;
            this.messageHistory = new ArrayList<>();
            this.createTime = System.currentTimeMillis();
            this.lock = new ReentrantLock();
        }

        /**
         * Add a message pair (user question + AI reply)
         * Automatically manages the history message window size
         */
        public void addMessage(String userQuestion, String aiAnswer) {
            lock.lock();
            try {
                // Add user message
                Map<String, String> userMsg = new HashMap<>();
                userMsg.put("role", "user");
                userMsg.put("content", userQuestion);
                messageHistory.add(userMsg);

                // Add AI reply
                Map<String, String> assistantMsg = new HashMap<>();
                assistantMsg.put("role", "assistant");
                assistantMsg.put("content", aiAnswer);
                messageHistory.add(assistantMsg);

                // Auto-cleanup: keep at most MAX_WINDOW_SIZE message pairs
                // Each pair contains 2 records (user + assistant)
                int maxMessages = MAX_WINDOW_SIZE * 2;
                while (messageHistory.size() > maxMessages) {
                    // Remove the oldest message pair (remove first 2 entries)
                    messageHistory.remove(0); // Remove oldest user message
                    if (!messageHistory.isEmpty()) {
                        messageHistory.remove(0); // Remove corresponding AI reply
                    }
                }

                logger.debug("Session {} history updated, current message pair count: {}",
                    sessionId, messageHistory.size() / 2);

            } finally {
                lock.unlock();
            }
        }

        /**
         * Get message history (thread-safe)
         * Returns a copy to avoid concurrent modification
         */
        public List<Map<String, String>> getHistory() {
            lock.lock();
            try {
                return new ArrayList<>(messageHistory);
            } finally {
                lock.unlock();
            }
        }

        /**
         * Clear message history
         */
        public void clearHistory() {
            lock.lock();
            try {
                messageHistory.clear();
                logger.info("Session {} history cleared", sessionId);
            } finally {
                lock.unlock();
            }
        }

        /**
         * Get the current message pair count
         */
        public int getMessagePairCount() {
            lock.lock();
            try {
                return messageHistory.size() / 2;
            } finally {
                lock.unlock();
            }
        }
    }

    /**
     * Chat request
     */
    @Setter
    @Getter
    public static class ChatRequest {
        @com.fasterxml.jackson.annotation.JsonProperty(value = "Id")
        @com.fasterxml.jackson.annotation.JsonAlias({"id", "ID"})
        private String Id;

        @com.fasterxml.jackson.annotation.JsonProperty(value = "Question")
        @com.fasterxml.jackson.annotation.JsonAlias({"question", "QUESTION"})
        private String Question;

    }

    /**
     * Clear session request
     */
    @Setter
    @Getter
    public static class ClearRequest {
        @com.fasterxml.jackson.annotation.JsonProperty(value = "Id")
        @com.fasterxml.jackson.annotation.JsonAlias({"id", "ID"})
        private String Id;
    }

    // ==================== Inner Classes ====================

    /**
     * Session info response
     */
    @Setter
    @Getter
    public static class SessionInfoResponse {
        private String sessionId;
        private int messagePairCount;
        private long createTime;
    }

    /**
     * Unified chat response format
     * Applicable to all non-streaming chat endpoints
     */
    @Setter
    @Getter
    public static class ChatResponse {
        private boolean success;
        private String answer;
        private String errorMessage;

        public static ChatResponse success(String answer) {
            ChatResponse response = new ChatResponse();
            response.setSuccess(true);
            response.setAnswer(answer);
            return response;
        }

        public static ChatResponse error(String errorMessage) {
            ChatResponse response = new ChatResponse();
            response.setSuccess(false);
            response.setErrorMessage(errorMessage);
            return response;
        }
    }

    /**
     * Unified SSE streaming message format
     * Applicable to all SSE streaming chat endpoints
     */
    @Setter
    @Getter
    public static class SseMessage {
        private String type;  // content: content chunk, error: error, done: complete
        private String data;

        public static SseMessage content(String data) {
            SseMessage message = new SseMessage();
            message.setType("content");
            message.setData(data);
            return message;
        }

        public static SseMessage error(String errorMessage) {
            SseMessage message = new SseMessage();
            message.setType("error");
            message.setData(errorMessage);
            return message;
        }

        public static SseMessage done() {
            SseMessage message = new SseMessage();
            message.setType("done");
            message.setData(null);
            return message;
        }
    }


    @Getter
    @Setter
    public static class ApiResponse<T> {
        private int code;
        private String message;
        private T data;

        public static <T> ApiResponse<T> success(T data) {
            ApiResponse<T> response = new ApiResponse<>();
            response.setCode(200);
            response.setMessage("success");
            response.setData(data);
            return response;
        }

        public static <T> ApiResponse<T> error(String message) {
            ApiResponse<T> response = new ApiResponse<>();
            response.setCode(500);
            response.setMessage(message);
            return response;
        }

    }
}
