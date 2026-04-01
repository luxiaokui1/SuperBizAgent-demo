package org.example.config;

import io.milvus.client.MilvusServiceClient;
import org.example.client.MilvusClientFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PreDestroy;

/**
 * Milvus configuration class
 * Responsible for creating and managing the MilvusServiceClient Bean
 */
@Configuration
@ConditionalOnProperty(name = "app.demo-mode", havingValue = "false", matchIfMissing = true)
public class MilvusConfig {

    private static final Logger logger = LoggerFactory.getLogger(MilvusConfig.class);

    @Autowired
    private MilvusClientFactory milvusClientFactory;

    private MilvusServiceClient milvusClient;

    /**
     * Create the MilvusServiceClient Bean
     *
     * @return MilvusServiceClient instance
     */
    @Bean
    public MilvusServiceClient milvusServiceClient() {
        logger.info("Initializing Milvus client...");
        milvusClient = milvusClientFactory.createClient();
        logger.info("Milvus client initialization complete");
        return milvusClient;
    }

    /**
     * Clean up resources on application shutdown
     */
    @PreDestroy
    public void cleanup() {
        if (milvusClient != null) {
            logger.info("Closing Milvus client connection...");
            milvusClient.close();
            logger.info("Milvus client connection closed");
        }
    }
}
