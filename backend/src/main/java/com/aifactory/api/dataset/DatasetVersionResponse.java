package com.aifactory.api.dataset;

import com.aifactory.domain.dataset.DatasetVersion;

import java.time.Instant;
import java.util.UUID;

public record DatasetVersionResponse(
        UUID id,
        UUID datasetId,
        int versionNumber,
        String originalFileName,
        String contentType,
        long fileSizeBytes,
        String sha256,
        Instant createdAt
) {
    public static DatasetVersionResponse from(DatasetVersion version) {
        return new DatasetVersionResponse(
                version.getId(),
                version.getDataset().getId(),
                version.getVersionNumber(),
                version.getOriginalFileName(),
                version.getContentType(),
                version.getFileSizeBytes(),
                version.getSha256(),
                version.getCreatedAt()
        );
    }
}
