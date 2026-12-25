package com.aifactory.api.dataset;

import com.aifactory.domain.dataset.DatasetPreparation;
import com.aifactory.domain.dataset.DatasetPreparationStatus;
import com.aifactory.domain.dataset.DatasetTransformationType;

import java.time.Instant;
import java.util.UUID;

public record DatasetPreparationResponse(
        UUID id,
        UUID sourceDatasetVersionId,
        UUID outputDatasetVersionId,
        DatasetTransformationType transformationType,
        DatasetPreparationStatus status,
        String summaryJson,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant startedAt,
        Instant completedAt
) {
    public static DatasetPreparationResponse from(DatasetPreparation preparation) {
        return new DatasetPreparationResponse(
                preparation.getId(),
                preparation.getSourceVersion().getId(),
                preparation.getOutputVersion() == null ? null : preparation.getOutputVersion().getId(),
                preparation.getTransformationType(),
                preparation.getStatus(),
                preparation.getSummaryJson(),
                preparation.getErrorMessage(),
                preparation.getCreatedAt(),
                preparation.getUpdatedAt(),
                preparation.getStartedAt(),
                preparation.getCompletedAt()
        );
    }
}
