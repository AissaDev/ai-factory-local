package com.aifactory.api.dataset;

import com.aifactory.domain.dataset.Dataset;
import com.aifactory.domain.project.DataClassification;

import java.time.Instant;
import java.util.UUID;

public record DatasetResponse(
        UUID id,
        UUID projectId,
        String name,
        String description,
        DataClassification dataClassification,
        Instant createdAt,
        Instant updatedAt,
        DatasetVersionResponse latestVersion
) {
    public static DatasetResponse from(Dataset dataset, DatasetVersionResponse latestVersion) {
        return new DatasetResponse(
                dataset.getId(),
                dataset.getProject().getId(),
                dataset.getName(),
                dataset.getDescription(),
                dataset.getDataClassification(),
                dataset.getCreatedAt(),
                dataset.getUpdatedAt(),
                latestVersion
        );
    }
}
