package com.aifactory.domain.production;

import com.aifactory.domain.dataset.DatasetVersion;
import com.aifactory.domain.model.BaseModelReference;
import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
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
@Table(name = "production_runs")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class ProductionRun {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private AIProject project;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 4_000)
    private String objective;

    @Enumerated(EnumType.STRING)
    @Column(name = "requested_strategy", nullable = false, length = 32)
    private ProductionStrategy requestedStrategy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ProductionStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_dataset_version_id")
    private DatasetVersion datasetVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_base_model_id")
    private BaseModelReference baseModel;

    @Enumerated(EnumType.STRING)
    @Column(name = "teacher_data_policy", nullable = false, length = 32)
    private TeacherDataPolicy teacherDataPolicy;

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

    private ProductionRun(
            AIProject project,
            String name,
            String objective,
            ProductionStrategy requestedStrategy,
            DatasetVersion datasetVersion,
            BaseModelReference baseModel,
            TeacherDataPolicy teacherDataPolicy,
            DataClassification dataClassification
    ) {
        this.project = project;
        this.name = name;
        this.objective = objective;
        this.requestedStrategy = requestedStrategy;
        this.status = ProductionStatus.DRAFT;
        this.datasetVersion = datasetVersion;
        this.baseModel = baseModel;
        this.teacherDataPolicy = teacherDataPolicy;
        this.dataClassification = dataClassification;
    }

    public static ProductionRun draft(
            AIProject project,
            String name,
            String objective,
            ProductionStrategy requestedStrategy,
            DatasetVersion datasetVersion,
            BaseModelReference baseModel,
            TeacherDataPolicy teacherDataPolicy,
            DataClassification dataClassification
    ) {
        return new ProductionRun(
                project,
                name,
                objective,
                requestedStrategy,
                datasetVersion,
                baseModel,
                teacherDataPolicy,
                dataClassification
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
