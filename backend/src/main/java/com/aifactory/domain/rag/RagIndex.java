package com.aifactory.domain.rag;

import com.aifactory.domain.dataset.DatasetVersion;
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
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rag_indexes")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class RagIndex {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private AIProject project;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dataset_version_id", nullable = false)
    private DatasetVersion datasetVersion;

    @Column(name = "embedding_model", nullable = false, length = 160)
    private String embeddingModel;

    @Column(name = "collection_name", nullable = false, length = 128)
    private String collectionName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private RagIndexStatus status;

    @Column(name = "chunk_count")
    private Integer chunkCount;

    @Column(name = "vector_dimensions")
    private Integer vectorDimensions;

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

    private RagIndex(
            AIProject project,
            DatasetVersion datasetVersion,
            String embeddingModel,
            String collectionName
    ) {
        this.project = project;
        this.datasetVersion = datasetVersion;
        this.embeddingModel = embeddingModel;
        this.collectionName = collectionName;
        this.status = RagIndexStatus.QUEUED;
    }

    public static RagIndex queued(
            AIProject project,
            DatasetVersion datasetVersion,
            String embeddingModel,
            String collectionName
    ) {
        return new RagIndex(project, datasetVersion, embeddingModel, collectionName);
    }

    public void markRunning() {
        if (status != RagIndexStatus.QUEUED) {
            throw new IllegalStateException("Seul un index en attente peut démarrer.");
        }
        status = RagIndexStatus.RUNNING;
        startedAt = Instant.now();
        errorMessage = null;
    }

    public void markSucceeded(int chunkCount, int vectorDimensions) {
        if (status != RagIndexStatus.RUNNING || chunkCount < 1 || vectorDimensions < 1) {
            throw new IllegalStateException("Les métadonnées de l'index sont invalides.");
        }
        this.chunkCount = chunkCount;
        this.vectorDimensions = vectorDimensions;
        this.errorMessage = null;
        this.status = RagIndexStatus.SUCCEEDED;
        this.completedAt = Instant.now();
    }

    public void markFailed(String message) {
        if (status != RagIndexStatus.QUEUED && status != RagIndexStatus.RUNNING) {
            throw new IllegalStateException("Seul un index en attente ou en cours peut échouer.");
        }
        this.status = RagIndexStatus.FAILED;
        this.errorMessage = safeMessage(message);
        this.completedAt = Instant.now();
    }

    public void markTimedOut() {
        if (status != RagIndexStatus.QUEUED && status != RagIndexStatus.RUNNING) {
            throw new IllegalStateException("Seul un index en attente ou en cours peut expirer.");
        }
        this.status = RagIndexStatus.TIMED_OUT;
        this.errorMessage = "L'indexation RAG a dépassé le délai maximal autorisé.";
        this.completedAt = Instant.now();
    }

    private String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "L'indexation RAG locale a échoué.";
        }
        String sanitized = message.replaceAll("[\\r\\n\\t]+", " ").trim();
        return sanitized.length() > 1_000 ? sanitized.substring(0, 1_000) : sanitized;
    }

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
