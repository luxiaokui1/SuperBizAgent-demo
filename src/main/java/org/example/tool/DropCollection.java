package org.example.tool;

import io.milvus.client.MilvusServiceClient;
import io.milvus.param.ConnectParam;
import io.milvus.param.R;
import io.milvus.param.RpcStatus;
import io.milvus.param.collection.DropCollectionParam;
import io.milvus.param.collection.HasCollectionParam;

/**
 * Utility class for dropping a Milvus collection
 * Used to clean up old data when rebuilding a collection
 */
public class DropCollection {

    public static void main(String[] args) {
        MilvusServiceClient client = null;

        try {
            // Connect to Milvus
            System.out.println("Connecting to Milvus localhost:19530...");
            client = new MilvusServiceClient(
                ConnectParam.newBuilder()
                    .withHost("localhost")
                    .withPort(19530)
                    .build()
            );
            System.out.println("✓ Connected successfully");

            String collectionName = "biz";

            // Check if collection exists
            R<Boolean> hasResponse = client.hasCollection(
                HasCollectionParam.newBuilder()
                    .withCollectionName(collectionName)
                    .build()
            );

            if (hasResponse.getData()) {
                System.out.println("Found collection: " + collectionName);
                System.out.println("Deleting...");

                // Drop the collection
                R<RpcStatus> dropResponse = client.dropCollection(
                    DropCollectionParam.newBuilder()
                        .withCollectionName(collectionName)
                        .build()
                );

                if (dropResponse.getStatus() == 0) {
                    System.out.println("✓ Collection dropped successfully");
                    System.out.println("\nPlease restart the Spring Boot application to automatically create a new FloatVector collection");
                } else {
                    System.err.println("✗ Deletion failed: " + dropResponse.getMessage());
                }
            } else {
                System.out.println("Collection '" + collectionName + "' does not exist");
            }

        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
        } finally {
            if (client != null) {
                client.close();
            }
        }
    }
}
