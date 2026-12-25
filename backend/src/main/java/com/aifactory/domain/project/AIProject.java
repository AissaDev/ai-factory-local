package com.aifactory.domain.project;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ai_projects")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class AIProject {

    @Id
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 2_000)
    private String description;

    @Column(name = "owner_subject", length = 255)
    private String ownerSubject;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_teacher_data_policy", nullable = false, length = 32)
    private TeacherDataPolicy defaultTeacherDataPolicy;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_data_classification", nullable = false, length = 32)
    private DataClassification defaultDataClassification;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "entity_version")
    private Long version;

    private AIProject(
            String name,
            String description,
            TeacherDataPolicy defaultTeacherDataPolicy,
            DataClassification defaultDataClassification,
            String ownerSubject
    ) {
        this.name = name;
        this.description = description;
        this.defaultTeacherDataPolicy = defaultTeacherDataPolicy;
        this.defaultDataClassification = defaultDataClassification;
        this.ownerSubject = ownerSubject;
    }

    public static AIProject create(
            String name,
            String description,
            TeacherDataPolicy defaultTeacherDataPolicy,
            DataClassification defaultDataClassification
    ) {
        return create(name, description, defaultTeacherDataPolicy, defaultDataClassification, null);
    }

    public static AIProject create(
            String name,
            String description,
            TeacherDataPolicy defaultTeacherDataPolicy,
            DataClassification defaultDataClassification,
            String ownerSubject
    ) {
        return new AIProject(
                name,
                description,
                defaultTeacherDataPolicy,
                defaultDataClassification,
                ownerSubject
        );
    }

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
