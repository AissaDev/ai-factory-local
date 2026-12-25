package com.aifactory.api.production;

import com.aifactory.domain.production.ProductionRun;
import com.aifactory.domain.production.ProductionStatus;
import com.aifactory.domain.production.ProductionStrategy;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;

import java.time.Instant;
import java.util.UUID;

public record ProductionRunResponse(
        UUID id,
        UUID projectId,
        String name,
        String objective,
        ProductionStrategy requestedStrategy,
        ProductionStatus status,
        UUID datasetVersionId,
        String baseModelReference,
        TeacherDataPolicy teacherDataPolicy,
        DataClassification dataClassification,
        Instant createdAt,
        Instant updatedAt,
        Long version
) {
    public static ProductionRunResponse from(ProductionRun run) {
        return new ProductionRunResponse(
                run.getId(),
                run.getProject().getId(),
                run.getName(),
                run.getObjective(),
                run.getRequestedStrategy(),
                run.getStatus(),
                run.getDatasetVersion() == null ? null : run.getDatasetVersion().getId(),
                run.getBaseModel() == null ? null : run.getBaseModel().getModelReference(),
                run.getTeacherDataPolicy(),
                run.getDataClassification(),
                run.getCreatedAt(),
                run.getUpdatedAt(),
                run.getVersion()
        );
    }
}
