package com.aifactory.api.model;

import com.aifactory.domain.model.BaseModelReference;
import com.aifactory.domain.model.ModelReferenceStatus;
import com.aifactory.domain.model.ModelSourceType;

import java.time.Instant;
import java.util.UUID;

public record BaseModelResponse(
        UUID id,
        UUID projectId,
        String displayName,
        String modelReference,
        ModelSourceType sourceType,
        String licenseIdentifier,
        ModelReferenceStatus status,
        Instant createdAt,
        Instant updatedAt
) {
    public static BaseModelResponse from(BaseModelReference model) {
        return new BaseModelResponse(
                model.getId(),
                model.getProject().getId(),
                model.getDisplayName(),
                model.getModelReference(),
                model.getSourceType(),
                model.getLicenseIdentifier(),
                model.getStatus(),
                model.getCreatedAt(),
                model.getUpdatedAt()
        );
    }
}
