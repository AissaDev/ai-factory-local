package com.aifactory.service.rag;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

public final class RagCollectionNames {

    private RagCollectionNames() {
    }

    public static String forProject(UUID projectId, String embeddingModel) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(embeddingModel.getBytes(StandardCharsets.UTF_8));
            String modelHash = HexFormat.of().formatHex(digest).substring(0, 12);
            return "rag_" + projectId.toString().replace("-", "") + "_" + modelHash;
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 n'est pas disponible.", exception);
        }
    }
}
