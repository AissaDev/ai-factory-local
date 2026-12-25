package com.aifactory.domain.dataset;

import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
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
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "datasets")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class Dataset {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private AIProject project;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 2_000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_classification", nullable = false, length = 32)
    private DataClassification dataClassification;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "entity_version")
    private Long version;

    private Dataset(
            AIProject project,
            String name,
            String description,
            DataClassification dataClassification
    ) {
        this.project = project;
        this.name = name;
        this.description = description;
        this.dataClassification = dataClassification;
    }

    public static Dataset create(
            AIProject project,
            String name,
            String description,
            DataClassification dataClassification
    ) {
        return new Dataset(project, name, description, dataClassification);
    }

    public void touch() {
        this.updatedAt = Instant.now();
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
