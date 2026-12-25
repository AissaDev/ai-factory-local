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
@Table(name = "dataset_analyses")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class DatasetAnalysis {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dataset_version_id", nullable = false)
    private DatasetVersion datasetVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private DatasetAnalysisStatus status;

    @Column(name = "profile_json", columnDefinition = "CLOB")
    private String profileJson;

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

    private DatasetAnalysis(DatasetVersion datasetVersion) {
        this.datasetVersion = datasetVersion;
        this.status = DatasetAnalysisStatus.QUEUED;
    }

    public static DatasetAnalysis queued(DatasetVersion datasetVersion) {
        return new DatasetAnalysis(datasetVersion);
    }

    public void markRunning() {
        this.status = DatasetAnalysisStatus.RUNNING;
        this.startedAt = Instant.now();
        this.errorMessage = null;
    }

    public void markSucceeded(String profileJson) {
        this.profileJson = profileJson;
        this.errorMessage = null;
        this.status = DatasetAnalysisStatus.SUCCEEDED;
        this.completedAt = Instant.now();
    }

    public void markFailed(String message) {
        this.profileJson = null;
        this.errorMessage = safeMessage(message);
        this.status = DatasetAnalysisStatus.FAILED;
        this.completedAt = Instant.now();
    }

    public void markTimedOut() {
        this.profileJson = null;
        this.errorMessage = "Le profilage a dépassé le délai maximal autorisé.";
        this.status = DatasetAnalysisStatus.TIMED_OUT;
        this.completedAt = Instant.now();
    }

    private String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "Le profilage du dataset a échoué.";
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
