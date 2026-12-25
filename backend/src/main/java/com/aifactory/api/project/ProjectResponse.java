package com.aifactory.api.project;

import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(
        UUID id,
        String name,
        String description,
        TeacherDataPolicy defaultTeacherDataPolicy,
        DataClassification defaultDataClassification,
        Instant createdAt,
        Instant updatedAt
) {
    public static ProjectResponse from(AIProject project) {
        return new ProjectResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getDefaultTeacherDataPolicy(),
                project.getDefaultDataClassification(),
                project.getCreatedAt(),
                project.getUpdatedAt()
        );
    }
}
