package com.aifactory.api.project;

import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateProjectRequest(
        @NotBlank @Size(max = 120) String name,
        @Size(max = 2_000) String description,
        TeacherDataPolicy defaultTeacherDataPolicy,
        DataClassification defaultDataClassification
) {
}
