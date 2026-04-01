package org.example.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * Document chunk
 */
@Setter
@Getter
public class DocumentChunk {

    // Getters and Setters
    /**
     * Chunk content
     */
    private String content;

    /**
     * Start position of the chunk in the original document
     */
    private int startIndex;

    /**
     * End position of the chunk in the original document
     */
    private int endIndex;

    /**
     * Chunk index (starting from 0)
     */
    private int chunkIndex;

    /**
     * Chunk title or contextual information
     */
    private String title;

    public DocumentChunk() {
    }

    public DocumentChunk(String content, int startIndex, int endIndex, int chunkIndex) {
        this.content = content;
        this.startIndex = startIndex;
        this.endIndex = endIndex;
        this.chunkIndex = chunkIndex;
    }

    @Override
    public String toString() {
        return "DocumentChunk{" +
                "chunkIndex=" + chunkIndex +
                ", title='" + title + '\'' +
                ", contentLength=" + (content != null ? content.length() : 0) +
                ", startIndex=" + startIndex +
                ", endIndex=" + endIndex +
                '}';
    }
}
