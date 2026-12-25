package com.aifactory.domain.model;

import com.aifactory.domain.project.AIProject;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "base_model_references",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_project_model_reference",
                columnNames = {"project_id", "model_reference"}
        )
)
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class BaseModelReference {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private AIProject project;

    @Column(name = "model_reference", nullable = false, length = 500)
    private String modelReference;

    @Column(name = "display_name", nullable = false, length = 160)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    private ModelSourceType sourceType;

    @Column(name = "license_identifier", length = 160)
    private String licenseIdentifier;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ModelReferenceStatus status;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "entity_version")
    private Long version;

    private BaseModelReference(
            AIProject project,
            String modelReference,
            String displayName,
            ModelSourceType sourceType,
            String licenseIdentifier
    ) {
        this.project = project;
        this.modelReference = modelReference;
        this.displayName = displayName;
        this.sourceType = sourceType;
        this.licenseIdentifier = licenseIdentifier;
        this.status = ModelReferenceStatus.REGISTERED;
    }

    public static BaseModelReference register(
            AIProject project,
            String modelReference,
            String displayName,
            ModelSourceType sourceType,
            String licenseIdentifier
    ) {
        return new BaseModelReference(project, modelReference, displayName, sourceType, licenseIdentifier);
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
