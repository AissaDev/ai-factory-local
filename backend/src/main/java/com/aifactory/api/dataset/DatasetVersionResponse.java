package com.aifactory.api.dataset;

import com.aifactory.domain.dataset.DatasetReviewStatus;
import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.domain.dataset.DatasetVersionKind;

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
        DatasetVersionKind kind,
        UUID sourceVersionId,
        DatasetReviewStatus reviewStatus,
        String transformationType,
        String transformationSummaryJson,
        String reviewComment,
        Instant reviewedAt,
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
                version.getKind(),
                version.getSourceVersion() == null ? null : version.getSourceVersion().getId(),
                version.getReviewStatus(),
                version.getTransformationType(),
                version.getTransformationSummaryJson(),
                version.getReviewComment(),
                version.getReviewedAt(),
                version.getCreatedAt()
        );
    }
}
