package org.example.service;

import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.MutationResult;
import io.milvus.param.R;
import io.milvus.param.RpcStatus;
import io.milvus.param.collection.LoadCollectionParam;
import io.milvus.param.dml.DeleteParam;
import io.milvus.param.dml.InsertParam;
import lombok.Getter;
import lombok.Setter;
import org.example.constant.MilvusConstants;
import org.example.dto.DocumentChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Vector index service
 * Responsible for reading files, generating vectors, and storing them in Milvus
 */
@Service
@ConditionalOnProperty(name = "app.demo-mode", havingValue = "false", matchIfMissing = true)
public class VectorIndexService {

    private static final Logger logger = LoggerFactory.getLogger(VectorIndexService.class);

    @Autowired
    private MilvusServiceClient milvusClient;

    @Autowired
    private VectorEmbeddingService embeddingService;

    @Autowired
    private DocumentChunkService chunkService;

    @Value("${file.upload.path}")
    private String uploadPath;

    /**
     * Index all files in the specified directory
     *
     * @param directoryPath Directory path (optional; defaults to the configured upload directory)
     * @return Indexing result; can be optimized by periodically rebuilding the index for all files in the directory
     */
    public IndexingResult indexDirectory(String directoryPath) {
        IndexingResult result = new IndexingResult();
        result.setStartTime(LocalDateTime.now());

        try {
            // Use the specified directory or the default upload directory
            String targetPath = (directoryPath != null && !directoryPath.trim().isEmpty())
                    ? directoryPath : uploadPath;

            Path dirPath = Paths.get(targetPath).normalize();
            File directory = dirPath.toFile();

            if (!directory.exists() || !directory.isDirectory()) {
                throw new IllegalArgumentException("Directory does not exist or is not a valid directory: " + targetPath);
            }

            result.setDirectoryPath(directory.getAbsolutePath());

            // Get all supported files
            File[] files = directory.listFiles((dir, name) ->
                name.endsWith(".txt") || name.endsWith(".md")
            );

            if (files == null || files.length == 0) {
                logger.warn("No supported files found in directory: {}", targetPath);
                result.setTotalFiles(0);
                result.setSuccess(true);
                result.setEndTime(LocalDateTime.now());
                return result;
            }

            result.setTotalFiles(files.length);
            logger.info("Starting directory indexing: {}, found {} files", targetPath, files.length);

            // Iterate and index each file
            for (File file : files) {
                try {
                    indexSingleFile(file.getAbsolutePath());
                    result.incrementSuccessCount();
                    logger.info("File indexed successfully: {}", file.getName());
                } catch (Exception e) {
                    result.incrementFailCount();
                    result.addFailedFile(file.getAbsolutePath(), e.getMessage());
                    logger.error("File indexing failed: {}", file.getName(), e);
                }
            }

            result.setSuccess(result.getFailCount() == 0);
            result.setEndTime(LocalDateTime.now());

            logger.info("Directory indexing complete: total={}, success={}, failed={}",
                result.getTotalFiles(), result.getSuccessCount(), result.getFailCount());

            return result;

        } catch (Exception e) {
            logger.error("Failed to index directory", e);
            result.setSuccess(false);
            result.setErrorMessage(e.getMessage());
            result.setEndTime(LocalDateTime.now());
            return result;
        }
    }

    /**
     * Index a single file
     *
     * @param filePath File path
     * @throws Exception if indexing fails
     */
    public void indexSingleFile(String filePath) throws Exception {
        Path path = Paths.get(filePath).normalize();
        File file = path.toFile();

        if (!file.exists() || !file.isFile()) {
            throw new IllegalArgumentException("File does not exist: " + filePath);
        }

        logger.info("Starting file indexing: {}", path);

        // 1. Read file content
        String content = Files.readString(path);
        logger.info("File read: {}, content length: {} characters", path, content.length());

        // 2. Delete old data for this file (if it exists)
        deleteExistingData(path.toString());

        // 3. Chunk the document
        List<DocumentChunk> chunks = chunkService.chunkDocument(content, path.toString());
        logger.info("Document chunking complete: {} -> {} chunks", filePath, chunks.size());

        // 4. Generate a vector for each chunk and insert into Milvus
        for (int i = 0; i < chunks.size(); i++) {
            DocumentChunk chunk = chunks.get(i);

            try {
                // Generate embedding
                List<Float> vector = embeddingService.generateEmbedding(chunk.getContent());

                // Build metadata (including file information)
                Map<String, Object> metadata = buildMetadata(path.toString(), chunk, chunks.size());

                // Insert into Milvus
                insertToMilvus(chunk.getContent(), vector, metadata, chunk.getChunkIndex());

                logger.info("Chunk {}/{} indexed successfully", i + 1, chunks.size());

            } catch (Exception e) {
                logger.error("Chunk {}/{} indexing failed", i + 1, chunks.size(), e);
                throw new RuntimeException("Chunk indexing failed: " + e.getMessage(), e);
            }
        }

        logger.info("File indexing complete: {}, total {} chunks", filePath, chunks.size());
    }

    /**
     * Delete old data for a file (based on metadata._source)
     */
    private void deleteExistingData(String filePath) {
        try {
            // Use a unified path separator (forward slash) for Milvus storage to avoid expression parsing errors
            // Convert the system path to a normalized format
            Path path = Paths.get(filePath).normalize();
            String normalizedPath = path.toString().replace(File.separator, "/");

            // Build the delete expression: metadata["_source"] == "xxx"
            String expr = String.format("metadata[\"_source\"] == \"%s\"", normalizedPath);

            logger.info("Preparing to delete old data, path: {}, expression: {}", normalizedPath, expr);

            // Ensure the collection is loaded (the delete operation requires the collection to be loaded)
            R<RpcStatus> loadResponse = milvusClient.loadCollection(
                LoadCollectionParam.newBuilder()
                    .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                    .build()
            );

            // Status code 65535 means the collection is already loaded; this is not an error
            if (loadResponse.getStatus() != 0 && loadResponse.getStatus() != 65535) {
                logger.warn("Failed to load collection: {}", loadResponse.getMessage());
                return;
            }

            DeleteParam deleteParam = DeleteParam.newBuilder()
                    .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                    .withExpr(expr)
                    .build();

            R<MutationResult> response = milvusClient.delete(deleteParam);

            if (response.getStatus() != 0) {
                logger.warn("Warning while deleting old data: {}", response.getMessage());
            } else {
                long deletedCount = response.getData().getDeleteCnt();
                logger.info("Old data deleted for file: {}, records deleted: {}", normalizedPath, deletedCount);
            }

        } catch (Exception e) {
            logger.warn("Failed to delete old data (may be the first time indexing): {}", e.getMessage());
        }
    }

    /**
     * Build metadata (including file information)
     */
    private Map<String, Object> buildMetadata(String filePath, DocumentChunk chunk, int totalChunks) {
        Map<String, Object> metadata = new HashMap<>();

        // Normalize the path: use a unified path separator (forward slash) for storage to ensure cross-platform consistency
        Path path = Paths.get(filePath).normalize();
        String normalizedPath = path.toString().replace(File.separator, "/");

        // File information
        Path fileName = path.getFileName();
        String fileNameStr = fileName != null ? fileName.toString() : "";
        String extension = "";
        int dotIndex = fileNameStr.lastIndexOf('.');
        if (dotIndex > 0) {
            extension = fileNameStr.substring(dotIndex);
        }

        metadata.put("_source", normalizedPath);
        metadata.put("_extension", extension);
        metadata.put("_file_name", fileNameStr);

        // Chunk information
        metadata.put("chunkIndex", chunk.getChunkIndex());
        metadata.put("totalChunks", totalChunks);

        // Title information
        if (chunk.getTitle() != null && !chunk.getTitle().isEmpty()) {
            metadata.put("title", chunk.getTitle());
        }

        return metadata;
    }

    /**
     * Insert a vector into Milvus
     */
    private void insertToMilvus(String content, List<Float> vector,
                                Map<String, Object> metadata, int chunkIndex) throws Exception {
        try {
            // Ensure the collection is loaded
            R<RpcStatus> loadResponse = milvusClient.loadCollection(
                LoadCollectionParam.newBuilder()
                    .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                    .build()
            );

            if (loadResponse.getStatus() != 0 && loadResponse.getStatus() != 65535) {
                throw new RuntimeException("Failed to load collection: " + loadResponse.getMessage());
            }

            // Generate a unique ID (using _source + chunk index)
            String source = (String) metadata.get("_source");
            String id = UUID.nameUUIDFromBytes((source + "_" + chunkIndex).getBytes()).toString();

            // Build field data
            List<InsertParam.Field> fields = new ArrayList<>();

            // ID field
            fields.add(new InsertParam.Field("id", Collections.singletonList(id)));

            // content field
            fields.add(new InsertParam.Field("content", Collections.singletonList(content)));

            // vector field
            fields.add(new InsertParam.Field("vector", Collections.singletonList(vector)));

            // metadata field (JSON object)
            com.google.gson.Gson gson = new com.google.gson.Gson();
            com.google.gson.JsonObject metadataJson = gson.toJsonTree(metadata).getAsJsonObject();
            fields.add(new InsertParam.Field("metadata", Collections.singletonList(metadataJson)));

            // Build insert parameters
            InsertParam insertParam = InsertParam.newBuilder()
                    .withCollectionName(MilvusConstants.MILVUS_COLLECTION_NAME)
                    .withFields(fields)
                    .build();

            // Execute the insert
            R<MutationResult> insertResponse = milvusClient.insert(insertParam);

            if (insertResponse.getStatus() != 0) {
                throw new RuntimeException("Failed to insert vector: " + insertResponse.getMessage());
            }

            logger.debug("Vector inserted successfully: id={}, source={}, chunk={}", id, source, chunkIndex);

        } catch (Exception e) {
            logger.error("Failed to insert vector into Milvus", e);
            throw e;
        }
    }

    /**
     * Indexing result class
     */
    @Getter
    public static class IndexingResult {
        @Setter
        private boolean success;
        @Setter
        private String directoryPath;
        @Setter
        private int totalFiles;
        private int successCount;
        private int failCount;
        @Setter
        private LocalDateTime startTime;
        @Setter
        private LocalDateTime endTime;
        @Setter
        private String errorMessage;
        private Map<String, String> failedFiles = new HashMap<>();

        public void incrementSuccessCount() {
            this.successCount++;
        }

        public void incrementFailCount() {
            this.failCount++;
        }

        public long getDurationMs() {
            if (startTime != null && endTime != null) {
                return java.time.Duration.between(startTime, endTime).toMillis();
            }
            return 0;
        }

        public void addFailedFile(String filePath, String error) {
            this.failedFiles.put(filePath, error);
        }
    }
}
