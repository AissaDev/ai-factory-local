package com.aifactory.api.rag;

import java.util.List;
import java.util.UUID;

public record RagAnswerResponse(
        String query,
        String embeddingModel,
        String chatModel,
        String answer,
        boolean grounded,
        List<Citation> citations
) {
    public record Citation(
            String id,
            String content,
            String fileName,
            int versionNumber,
            String sourceLocator,
            double score,
            UUID datasetId,
            UUID datasetVersionId,
            int chunkIndex
    ) {
    }
}
