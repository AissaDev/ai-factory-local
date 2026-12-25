package com.aifactory.domain.dataset;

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
@Table(name = "dataset_preparations")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class DatasetPreparation {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_version_id", nullable = false)
    private DatasetVersion sourceVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "output_version_id", unique = true)
    private DatasetVersion outputVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "transformation_type", nullable = false, length = 64)
    private DatasetTransformationType transformationType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private DatasetPreparationStatus status;

    @Column(name = "summary_json", columnDefinition = "TEXT")
    private String summaryJson;

    @Column(name = "error_message", length = 1_000)
    private String errorMessage;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant startedAt;

    private Instant completedAt;

    @Version
    @Column(name = "entity_version")
    private Long version;

    private DatasetPreparation(
            DatasetVersion sourceVersion,
            DatasetTransformationType transformationType
    ) {
        this.sourceVersion = sourceVersion;
        this.transformationType = transformationType;
        this.status = DatasetPreparationStatus.QUEUED;
    }

    public static DatasetPreparation queued(
            DatasetVersion sourceVersion,
            DatasetTransformationType transformationType
    ) {
        return new DatasetPreparation(sourceVersion, transformationType);
    }

    public void markRunning() {
        requireStatus(DatasetPreparationStatus.QUEUED);
        this.status = DatasetPreparationStatus.RUNNING;
        this.startedAt = Instant.now();
        this.errorMessage = null;
    }

    public void markReadyForReview(DatasetVersion outputVersion, String summaryJson) {
        requireStatus(DatasetPreparationStatus.RUNNING);
        if (outputVersion == null || outputVersion.getKind() != DatasetVersionKind.PREPARED
                || outputVersion.getReviewStatus() != DatasetReviewStatus.PENDING) {
            throw new IllegalArgumentException("La version de sortie doit être préparée et en attente de revue.");
        }
        this.outputVersion = outputVersion;
        this.summaryJson = summaryJson;
        this.errorMessage = null;
        this.status = DatasetPreparationStatus.READY_FOR_REVIEW;
        this.completedAt = Instant.now();
    }

    public void approve() {
        requireStatus(DatasetPreparationStatus.READY_FOR_REVIEW);
        this.status = DatasetPreparationStatus.APPROVED;
    }

    public void reject() {
        requireStatus(DatasetPreparationStatus.READY_FOR_REVIEW);
        this.status = DatasetPreparationStatus.REJECTED;
    }

    public void markFailed(String message) {
        if (status != DatasetPreparationStatus.QUEUED && status != DatasetPreparationStatus.RUNNING) {
            throw new IllegalStateException("Seule une préparation en attente ou en cours peut échouer.");
        }
        this.status = DatasetPreparationStatus.FAILED;
        this.errorMessage = safeMessage(message);
        this.completedAt = Instant.now();
    }

    public void markTimedOut() {
        if (status != DatasetPreparationStatus.QUEUED && status != DatasetPreparationStatus.RUNNING) {
            throw new IllegalStateException("Seule une préparation en attente ou en cours peut expirer.");
        }
        this.status = DatasetPreparationStatus.TIMED_OUT;
        this.errorMessage = "La préparation du dataset a dépassé le délai maximal autorisé.";
        this.completedAt = Instant.now();
    }

    private void requireStatus(DatasetPreparationStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Transition de préparation invalide : " + status + " → " + expected);
        }
    }

    private String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "La préparation du dataset a échoué.";
        }
        String sanitized = message.replaceAll("[\\r\\n\\t]+", " ").trim();
        return sanitized.length() > 1_000 ? sanitized.substring(0, 1_000) : sanitized;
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
