package org.example.service;

import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import org.example.agent.tool.DateTimeTools;
import org.example.agent.tool.InternalDocsTools;
import org.example.agent.tool.QueryLogsTools;
import org.example.agent.tool.QueryMetricsTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Chat service
 * Encapsulates common logic for ReactAgent conversations, including model creation,
 * system prompt construction, and agent configuration
 */
@Service
@ConditionalOnProperty(name = "app.demo-mode", havingValue = "false", matchIfMissing = true)
public class ChatService {

    private static final Logger logger = LoggerFactory.getLogger(ChatService.class);

    @Autowired
    private InternalDocsTools internalDocsTools;

    @Autowired
    private DateTimeTools dateTimeTools;

    @Autowired
    private QueryMetricsTools queryMetricsTools;

    @Autowired(required = false)  // Only registered in mock mode, so set to optional; injected via MCP config in production
    private QueryLogsTools queryLogsTools;

    @Autowired
    private ToolCallbackProvider tools;

    @Value("${spring.ai.dashscope.api-key}")
    private String dashScopeApiKey;

    @Value("${deepseek.base-url:https://api.deepseek.com}")
    private String deepseekBaseUrl;

    @Value("${rag.model:deepseek-chat}")
    private String modelName;

    /**
     * Create a ChatModel
     * @param temperature Controls randomness (0.0-1.0)
     * @param maxTokens Maximum output length
     * @param topP Nucleus sampling parameter
     */
    public ChatModel createChatModel(double temperature, int maxTokens, double topP) {
        DeepSeekApi deepSeekApi = DeepSeekApi.builder()
                .baseUrl(deepseekBaseUrl)
                .apiKey(dashScopeApiKey)
                .build();
        return DeepSeekChatModel.builder()
                .deepSeekApi(deepSeekApi)
                .defaultOptions(DeepSeekChatOptions.builder()
                        .model(modelName)
                        .temperature(temperature)
                        .maxTokens(maxTokens)
                        .topP(topP)
                        .build())
                .build();
    }

    /**
     * Create a standard conversation ChatModel (with default parameters)
     */
    public ChatModel createStandardChatModel() {
        return createChatModel(0.7, 2000, 0.9);
    }

    /**
     * Build the system prompt (including message history)
     * @param history List of historical messages
     * @return The complete system prompt
     */
    public String buildSystemPrompt(List<Map<String, String>> history) {
        StringBuilder systemPromptBuilder = new StringBuilder();

        // Base system prompt
        systemPromptBuilder.append("You are a professional intelligent assistant capable of retrieving the current time, querying weather information, searching the internal document knowledge base, and querying Prometheus alert information.\n");
        systemPromptBuilder.append("When the user asks time-related questions, use the getCurrentDateTime tool.\n");
        systemPromptBuilder.append("When the user needs to query internal company documents, processes, best practices, or technical guides, use the queryInternalDocs tool.\n");
        systemPromptBuilder.append("When the user needs to query Prometheus alerts, monitoring metrics, or system alert status, use the queryPrometheusAlerts tool.\n");
        systemPromptBuilder.append("When the user needs to query Tencent Cloud logs, call the Tencent Cloud MCP service; the default region is ap-guangzhou and the query time range is the past month.\n\n");

        // Append message history
        if (!history.isEmpty()) {
            systemPromptBuilder.append("--- Conversation History ---\n");
            for (Map<String, String> msg : history) {
                String role = msg.get("role");
                String content = msg.get("content");
                if ("user".equals(role)) {
                    systemPromptBuilder.append("User: ").append(content).append("\n");
                } else if ("assistant".equals(role)) {
                    systemPromptBuilder.append("Assistant: ").append(content).append("\n");
                }
            }
            systemPromptBuilder.append("--- End of Conversation History ---\n\n");
        }

        systemPromptBuilder.append("Based on the conversation history above, please answer the user's new question.");

        return systemPromptBuilder.toString();
    }

    /**
     * Dynamically build the method tools array
     * Decides whether to include QueryLogsTools based on cls.mock-enabled
     */
    public Object[] buildMethodToolsArray() {
        if (queryLogsTools != null) {
            // Mock mode: include QueryLogsTools
            return new Object[]{dateTimeTools, internalDocsTools, queryMetricsTools, queryLogsTools};
        } else {
            // Production mode: exclude QueryLogsTools (log query is provided by MCP)
            return new Object[]{dateTimeTools, internalDocsTools, queryMetricsTools};
        }
    }

    /**
     * Get the tool callback list — tools provided by the MCP service
     */
    public ToolCallback[] getToolCallbacks() {
        return tools.getToolCallbacks();
    }

    /**
     * Log the list of available tools — tools provided by the MCP service
     */
    public void logAvailableTools() {
        ToolCallback[] toolCallbacks = tools.getToolCallbacks();
        logger.info("Available tools:");
        for (ToolCallback toolCallback : toolCallbacks) {
            logger.info(">>> {}", toolCallback.getToolDefinition().name());
        }
    }

    /**
     * Create a ReactAgent
     * @param chatModel The chat model
     * @param systemPrompt The system prompt
     * @return A configured ReactAgent
     */
    public ReactAgent createReactAgent(ChatModel chatModel, String systemPrompt) {
        return ReactAgent.builder()
                .name("intelligent_assistant")
                .model(chatModel)
                .systemPrompt(systemPrompt)
                .methodTools(buildMethodToolsArray())
                .tools(getToolCallbacks())
                .build();
    }

    /**
     * Execute a ReactAgent conversation (non-streaming)
     * @param agent ReactAgent instance
     * @param question The user's question
     * @return The AI reply
     */
    public String executeChat(ReactAgent agent, String question) throws GraphRunnerException {
        logger.info("Executing ReactAgent.call() - automatically handling tool calls");
        var response = agent.call(question);
        String answer = response.getText();
        logger.info("ReactAgent conversation completed, answer length: {}", answer.length());
        return answer;
    }
}
