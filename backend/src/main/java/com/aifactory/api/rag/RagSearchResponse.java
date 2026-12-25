package com.aifactory.api.rag;

import java.util.List;
import java.util.UUID;

public record RagSearchResponse(
        String query,
        String embeddingModel,
        List<RagSearchHit> hits
) {
    public record RagSearchHit(
            double score,
            String content,
            UUID datasetId,
            UUID datasetVersionId,
            int versionNumber,
            String fileName,
            int chunkIndex,
            String sourceLocator
    ) {
    }
}
