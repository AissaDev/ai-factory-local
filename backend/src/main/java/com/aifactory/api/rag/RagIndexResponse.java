package com.aifactory.api.rag;

import com.aifactory.domain.rag.RagIndex;
import com.aifactory.domain.rag.RagIndexStatus;

import java.time.Instant;
import java.util.UUID;

public record RagIndexResponse(
        UUID id,
        UUID datasetId,
        UUID datasetVersionId,
        int versionNumber,
        String fileName,
        String embeddingModel,
        RagIndexStatus status,
        Integer chunkCount,
        Integer vectorDimensions,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant startedAt,
        Instant completedAt
) {
    public static RagIndexResponse from(RagIndex index) {
        var source = index.getDatasetVersion();
        return new RagIndexResponse(
                index.getId(),
                source.getDataset().getId(),
                source.getId(),
                source.getVersionNumber(),
                source.getOriginalFileName(),
                index.getEmbeddingModel(),
                index.getStatus(),
                index.getChunkCount(),
                index.getVectorDimensions(),
                index.getErrorMessage(),
                index.getCreatedAt(),
                index.getUpdatedAt(),
                index.getStartedAt(),
                index.getCompletedAt()
        );
    }
}
