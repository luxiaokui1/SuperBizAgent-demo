package org.example.service;

import com.alibaba.dashscope.embeddings.TextEmbedding;
import com.alibaba.dashscope.embeddings.TextEmbeddingParam;
import com.alibaba.dashscope.embeddings.TextEmbeddingResult;
import com.alibaba.dashscope.embeddings.TextEmbeddingOutput;
import com.alibaba.dashscope.embeddings.TextEmbeddingResultItem;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.alibaba.dashscope.utils.Constants;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Vector embedding service
 * Uses Alibaba Cloud DashScope Text Embedding API
 */
@Service
@ConditionalOnProperty(name = "app.demo-mode", havingValue = "false", matchIfMissing = true)
public class VectorEmbeddingService {

    private static final Logger logger = LoggerFactory.getLogger(VectorEmbeddingService.class);

    @Value("${dashscope.api.key}")
    private String apiKey;

    @Value("${dashscope.embedding.model}")
    private String model;

    private TextEmbedding textEmbedding;

    @PostConstruct
    public void init() {
        // Validate API Key
        if (apiKey == null || apiKey.trim().isEmpty() || apiKey.equals("your-api-key-here")) {
            logger.error("API Key is not properly configured! Current value: {}", apiKey);
            throw new IllegalStateException("Please set the environment variable DASHSCOPE_API_KEY or configure the correct API Key in application.yml");
        }

        // Print the API Key prefix for debugging (do not print the full key for security)
        String maskedKey = apiKey.length() > 8 ?
            apiKey.substring(0, 8) + "..." + apiKey.substring(apiKey.length() - 4) :
            "***";
        logger.info("API Key loaded: {}", maskedKey);

        // Set the global API Key (ensure it is set successfully)
        Constants.apiKey = apiKey;

        // Verify that the API Key was set successfully
        if (Constants.apiKey == null || Constants.apiKey.isEmpty()) {
            logger.error("Failed to set Constants.apiKey!");
            throw new IllegalStateException("Failed to set API Key to Constants");
        }

        logger.info("Constants.apiKey has been set: {}", Constants.apiKey.substring(0, Math.min(8, Constants.apiKey.length())) + "...");

        // Create a TextEmbedding instance
        textEmbedding = new TextEmbedding();

        logger.info("Alibaba Cloud DashScope Embedding service initialized, model: {}", model);
    }

    /**
     * Generate a vector embedding
     * Calls the Alibaba Cloud DashScope Text Embedding API
     *
     * @param content Text content
     * @return Vector embedding (list of floats)
     */
    public List<Float> generateEmbedding(String content) {
        try {
            if (content == null || content.trim().isEmpty()) {
                logger.warn("Content is empty; cannot generate embedding");
                throw new IllegalArgumentException("Content cannot be empty");
            }

            logger.debug("Starting embedding generation, content length: {} characters", content.length());

            // Ensure the API Key is set (in case it was overwritten elsewhere)
            if (Constants.apiKey == null || Constants.apiKey.isEmpty()) {
                logger.warn("Detected that Constants.apiKey is empty; resetting");
                Constants.apiKey = apiKey;
            }

            logger.debug("Constants.apiKey before API call: {}",
                Constants.apiKey != null ? Constants.apiKey.substring(0, Math.min(8, Constants.apiKey.length())) + "..." : "null");

            // Build request parameters
            TextEmbeddingParam param = TextEmbeddingParam
                    .builder()
                    .model(model)
                    .texts(Collections.singletonList(content))
                    .build();

            // Call the API
            TextEmbeddingResult result = textEmbedding.call(param);

            // Check the result
            List<Float> floatEmbedding = getFloats(result);

            logger.info("Successfully generated embedding, content length: {} characters, vector dimension: {}",
                content.length(), floatEmbedding.size());

            return floatEmbedding;

        } catch (NoApiKeyException e) {
            logger.error("API Key is not set or is invalid", e);
            throw new RuntimeException("API Key is not set; please configure dashscope.api.key", e);
        } catch (Exception e) {
            logger.error("Failed to generate embedding, content length: {}", content != null ? content.length() : 0, e);
            throw new RuntimeException("Failed to generate embedding: " + e.getMessage(), e);
        }
    }

    @NotNull
    private static List<Float> getFloats(TextEmbeddingResult result) {
        if (result == null || result.getOutput() == null || result.getOutput().getEmbeddings() == null) {
            throw new RuntimeException("DashScope API returned an empty result");
        }

        TextEmbeddingOutput output = result.getOutput();
        List<TextEmbeddingResultItem> embeddings = output.getEmbeddings();

        if (embeddings.isEmpty()) {
            throw new RuntimeException("DashScope API returned an empty embedding list");
        }

        // Get the embedding for the first text
        List<Double> embeddingDoubles = embeddings.get(0).getEmbedding();

        // Convert to List<Float>
        List<Float> floatEmbedding = new ArrayList<>(embeddingDoubles.size());
        for (Double value : embeddingDoubles) {
            floatEmbedding.add(value.floatValue());
        }
        return floatEmbedding;
    }

    /**
     * Batch generate vector embeddings
     *
     * @param contents List of text content
     * @return List of vector embeddings
     */
    public List<List<Float>> generateEmbeddings(List<String> contents) {
        try {
            if (contents == null || contents.isEmpty()) {
                logger.warn("Content list is empty; cannot generate embeddings");
                return Collections.emptyList();
            }

            logger.info("Starting batch embedding generation, count: {}", contents.size());

            // Ensure the API Key is set
            if (Constants.apiKey == null || Constants.apiKey.isEmpty()) {
                logger.warn("Detected that Constants.apiKey is empty; resetting");
                Constants.apiKey = apiKey;
            }

            // Build request parameters - batch input
            TextEmbeddingParam param = TextEmbeddingParam
                    .builder()
                    .model(model)
                    .texts(contents)
                    .build();

            // Call the API
            TextEmbeddingResult result = textEmbedding.call(param);

            // Check the result
            if (result == null || result.getOutput() == null || result.getOutput().getEmbeddings() == null) {
                throw new RuntimeException("Batch DashScope API returned an empty result");
            }

            List<TextEmbeddingResultItem> embeddingItems = result.getOutput().getEmbeddings();

            if (embeddingItems.isEmpty()) {
                throw new RuntimeException("Batch DashScope API returned an empty embedding list");
            }

            // Convert the results
            List<List<Float>> embeddings = new ArrayList<>();
            for (TextEmbeddingResultItem item : embeddingItems) {
                List<Double> embeddingDoubles = item.getEmbedding();
                List<Float> embedding = new ArrayList<>(embeddingDoubles.size());
                for (Double value : embeddingDoubles) {
                    embedding.add(value.floatValue());
                }
                embeddings.add(embedding);
            }

            logger.info("Successfully batch generated embeddings, count: {}, dimension: {}",
                embeddings.size(),
                embeddings.isEmpty() ? 0 : embeddings.get(0).size());

            return embeddings;

        } catch (NoApiKeyException e) {
            logger.error("API Key is not set or invalid during batch call", e);
            throw new RuntimeException("API Key is not set; please configure dashscope.api.key", e);
        } catch (Exception e) {
            logger.error("Failed to batch generate embeddings", e);
            throw new RuntimeException("Failed to batch generate embeddings: " + e.getMessage(), e);
        }
    }

    /**
     * Generate a query vector
     *
     * @param query Query text
     * @return Vector embedding
     */
    public List<Float> generateQueryVector(String query) {
        return generateEmbedding(query);
    }

    /**
     * Calculate the cosine similarity between two vectors
     *
     * @param vector1 Vector 1
     * @param vector2 Vector 2
     * @return Cosine similarity [-1, 1]
     */
    public float calculateCosineSimilarity(List<Float> vector1, List<Float> vector2) {
        if (vector1.size() != vector2.size()) {
            throw new IllegalArgumentException("Vector dimensions do not match");
        }

        float dotProduct = 0.0f;
        float norm1 = 0.0f;
        float norm2 = 0.0f;

        for (int i = 0; i < vector1.size(); i++) {
            dotProduct += vector1.get(i) * vector2.get(i);
            norm1 += vector1.get(i) * vector1.get(i);
            norm2 += vector2.get(i) * vector2.get(i);
        }

        return dotProduct / (float) (Math.sqrt(norm1) * Math.sqrt(norm2));
    }
}
