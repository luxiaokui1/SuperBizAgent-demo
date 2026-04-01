package org.example.service;

import com.alibaba.dashscope.aigc.generation.Generation;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.aigc.generation.GenerationResult;
import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.alibaba.dashscope.exception.ApiException;
import com.alibaba.dashscope.exception.InputRequiredException;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.alibaba.dashscope.utils.Constants;
import io.reactivex.Flowable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * RAG (Retrieval-Augmented Generation) service
 * Combines vector retrieval and large language models to generate answers
 */
@Service
@ConditionalOnProperty(name = "app.demo-mode", havingValue = "false", matchIfMissing = true)
public class RagService {

    private static final Logger logger = LoggerFactory.getLogger(RagService.class);

    @Autowired
    private VectorSearchService vectorSearchService;

    @Value("${dashscope.api.key}")
    private String apiKey;

    @Value("${rag.top-k:3}")
    private int topK;

    @Value("${rag.model:qwen3-30b-a3b-thinking-2507}")
    private String model;

    private Generation generation;

    @PostConstruct
    public void init() {
        // Set API Key and Base URL
        Constants.apiKey = apiKey;
        Constants.baseHttpApiUrl = "https://dashscope.aliyuncs.com/api/v1";

        // Create a Generation instance
        generation = new Generation();

        logger.info("RAG service initialized, model: {}, topK: {}", model, topK);
    }

    /**
     * Process a user question with streaming (without message history)
     *
     * @param question User question
     * @param callback Streaming callback interface
     */
    public void queryStream(String question, StreamCallback callback) {
        queryStream(question, new ArrayList<>(), callback);
    }

    /**
     * Process a user question with streaming (with message history)
     *
     * @param question User question
     * @param history  List of historical messages, format: [{"role": "user", "content": "..."}, {"role": "assistant", "content": "..."}]
     * @param callback Streaming callback interface
     */
    public void queryStream(String question, List<Map<String, String>> history, StreamCallback callback) {
        try {
            logger.info("Received RAG streaming query: {}", question);

            // 1. Retrieve relevant documents from the vector database
            List<VectorSearchService.SearchResult> searchResults =
                vectorSearchService.searchSimilarDocuments(question, topK);

            // Send retrieval results
            callback.onSearchResults(searchResults);

            if (searchResults.isEmpty()) {
                logger.warn("No relevant documents found");
                callback.onComplete("Sorry, I could not find relevant information in the knowledge base to answer your question.", "");
                return;
            }

            // 2. Build context and prompt
            String context = buildContext(searchResults);
            String prompt = buildPrompt(question, context);

            // 3. Call the LLM with streaming (passing message history)
            generateAnswerStream(prompt, history, callback);

        } catch (Exception e) {
            logger.error("RAG streaming query failed", e);
            callback.onError(e);
        }
    }

    /**
     * Build context
     */
    private String buildContext(List<VectorSearchService.SearchResult> searchResults) {
        StringBuilder context = new StringBuilder();

        for (int i = 0; i < searchResults.size(); i++) {
            VectorSearchService.SearchResult result = searchResults.get(i);
            context.append("[Reference ").append(i + 1).append("]\n");
            context.append(result.getContent()).append("\n\n");
        }

        return context.toString();
    }

    /**
     * Build prompt
     */
    private String buildPrompt(String question, String context) {
        return String.format(
            "You are a professional AI assistant. Please answer the user's question based on the following reference materials.\n\n" +
            "Reference materials:\n%s\n" +
            "User question: %s\n\n" +
            "Please provide an accurate and detailed answer based on the reference materials above. If the reference materials do not contain relevant information, please state so clearly.",
            context, question
        );
    }

    /**
     * Generate an answer (streaming)
     *
     * @param prompt   Prompt for the current question
     * @param history  List of historical messages
     * @param callback Streaming callback interface
     */
    private void generateAnswerStream(String prompt, List<Map<String, String>> history, StreamCallback callback)
            throws NoApiKeyException, ApiException, InputRequiredException {

        // Build the message list: historical messages + current question
        List<Message> messages = new ArrayList<>();

        // Add historical messages
        for (Map<String, String> historyMsg : history) {
            String role = historyMsg.get("role");
            String content = historyMsg.get("content");

            if ("user".equals(role)) {
                messages.add(Message.builder()
                        .role(Role.USER.getValue())
                        .content(content)
                        .build());
            } else if ("assistant".equals(role)) {
                messages.add(Message.builder()
                        .role(Role.ASSISTANT.getValue())
                        .content(content)
                        .build());
            }
        }

        // Add the current user question
        Message userMsg = Message.builder()
                .role(Role.USER.getValue())
                .content(prompt)
                .build();
        messages.add(userMsg);

        logger.debug("Number of messages sent to the AI model: {} (including {} historical messages)",
            messages.size(), history.size());

        GenerationParam param = GenerationParam.builder()
                .apiKey(apiKey)
                .model(model)
                .incrementalOutput(true)
                .resultFormat("message")
                .messages(messages)
                .build();

        logger.info("Starting streaming call to AI model...");

        Flowable<GenerationResult> result = generation.streamCall(param);

        StringBuilder reasoningContent = new StringBuilder();
        StringBuilder finalContent = new StringBuilder();

        logger.info("Starting to receive AI model streaming response...");

        result.blockingForEach(message -> {
            if (message.getOutput() != null &&
                message.getOutput().getChoices() != null &&
                !message.getOutput().getChoices().isEmpty()) {

                // Get message content
                // Note: the qwen3-30b-a3b-thinking-2507 model returns the full content in `content`
                // The reasoning portion may need to be extracted in a special way or may already be included in `content`
                String content = message.getOutput().getChoices().get(0).getMessage().getContent();

                if (content != null && !content.isEmpty()) {
                    logger.debug("Received AI model content chunk: {}", content);

                    // For thinking models, `content` may include the reasoning process and the final answer
                    // Here we return all content as the answer
                    finalContent.append(content);
                    callback.onContentChunk(content);

                    logger.debug("onContentChunk callback invoked");
                } else {
                    logger.debug("Received empty content chunk, skipping");
                }
            }
        });

        logger.info("AI model streaming response complete, total content length: {}", finalContent.length());

        callback.onComplete(finalContent.toString(), reasoningContent.toString());
        logger.info("onComplete callback invoked");
    }

    /**
     * Streaming callback interface
     */
    public interface StreamCallback {
        void onSearchResults(List<VectorSearchService.SearchResult> results);
        void onReasoningChunk(String chunk);
        void onContentChunk(String chunk);
        void onComplete(String fullContent, String fullReasoning);
        void onError(Exception e);
    }
}
