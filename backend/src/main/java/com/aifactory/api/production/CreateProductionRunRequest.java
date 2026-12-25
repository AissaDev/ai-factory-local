package com.aifactory.api.production;

import com.aifactory.domain.production.ProductionStrategy;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateProductionRunRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 4_000) String objective,
        ProductionStrategy requestedStrategy,
        UUID datasetVersionId,
        @Size(max = 500) String baseModelReference,
        TeacherDataPolicy teacherDataPolicy,
        DataClassification dataClassification
) {
}
