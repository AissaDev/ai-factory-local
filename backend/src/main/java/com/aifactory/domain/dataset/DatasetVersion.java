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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "dataset_versions",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_dataset_version_number",
                columnNames = {"dataset_id", "version_number"}
        )
)
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class DatasetVersion {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dataset_id", nullable = false)
    private Dataset dataset;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(name = "original_file_name", nullable = false, length = 255)
    private String originalFileName;

    @Column(name = "content_type", nullable = false, length = 150)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private long fileSizeBytes;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "storage_key", nullable = false, unique = true, length = 500)
    private String storageKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "version_kind", length = 24)
    private DatasetVersionKind kind;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_version_id")
    private DatasetVersion sourceVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_status", length = 24)
    private DatasetReviewStatus reviewStatus;

    @Column(name = "transformation_type", length = 64)
    private String transformationType;

    @Column(name = "transformation_summary_json", columnDefinition = "TEXT")
    private String transformationSummaryJson;

    @Column(name = "review_comment", length = 1_000)
    private String reviewComment;

    private Instant reviewedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "entity_version")
    private Long version;

    private DatasetVersion(
            UUID id,
            Dataset dataset,
            int versionNumber,
            String originalFileName,
            String contentType,
            long fileSizeBytes,
            String sha256,
            String storageKey,
            DatasetVersionKind kind,
            DatasetVersion sourceVersion,
            DatasetReviewStatus reviewStatus,
            String transformationType,
            String transformationSummaryJson
    ) {
        this.id = id;
        this.dataset = dataset;
        this.versionNumber = versionNumber;
        this.originalFileName = originalFileName;
        this.contentType = contentType;
        this.fileSizeBytes = fileSizeBytes;
        this.sha256 = sha256;
        this.storageKey = storageKey;
        this.kind = kind;
        this.sourceVersion = sourceVersion;
        this.reviewStatus = reviewStatus;
        this.transformationType = transformationType;
        this.transformationSummaryJson = transformationSummaryJson;
    }

    public static DatasetVersion create(
            UUID id,
            Dataset dataset,
            int versionNumber,
            String originalFileName,
            String contentType,
            long fileSizeBytes,
            String sha256,
            String storageKey
    ) {
        return new DatasetVersion(
                id,
                dataset,
                versionNumber,
                originalFileName,
                contentType,
                fileSizeBytes,
                sha256,
                storageKey,
                DatasetVersionKind.SOURCE,
                null,
                DatasetReviewStatus.NOT_REQUIRED,
                null,
                null
        );
    }

    public static DatasetVersion prepared(
            UUID id,
            Dataset dataset,
            int versionNumber,
            String originalFileName,
            String contentType,
            long fileSizeBytes,
            String sha256,
            String storageKey,
            DatasetVersion sourceVersion,
            String transformationType,
            String transformationSummaryJson
    ) {
        if (sourceVersion == null || !sourceVersion.getDataset().getId().equals(dataset.getId())) {
            throw new IllegalArgumentException("La version source doit appartenir au même dataset.");
        }
        return new DatasetVersion(
                id,
                dataset,
                versionNumber,
                originalFileName,
                contentType,
                fileSizeBytes,
                sha256,
                storageKey,
                DatasetVersionKind.PREPARED,
                sourceVersion,
                DatasetReviewStatus.PENDING,
                transformationType,
                transformationSummaryJson
        );
    }

    public void approve(String comment) {
        requirePendingReview();
        this.reviewStatus = DatasetReviewStatus.APPROVED;
        this.reviewComment = normalizeReviewComment(comment);
        this.reviewedAt = Instant.now();
    }

    public void reject(String comment) {
        requirePendingReview();
        this.reviewStatus = DatasetReviewStatus.REJECTED;
        this.reviewComment = normalizeReviewComment(comment);
        this.reviewedAt = Instant.now();
    }

    private void requirePendingReview() {
        if (kind != DatasetVersionKind.PREPARED || reviewStatus != DatasetReviewStatus.PENDING) {
            throw new IllegalStateException("Seule une version préparée en attente peut être examinée.");
        }
    }

    private String normalizeReviewComment(String comment) {
        if (comment == null || comment.isBlank()) {
            return null;
        }
        String normalized = comment.trim();
        return normalized.length() > 1_000 ? normalized.substring(0, 1_000) : normalized;
    }

    public DatasetVersionKind getKind() {
        return kind == null ? DatasetVersionKind.SOURCE : kind;
    }

    public DatasetReviewStatus getReviewStatus() {
        return reviewStatus == null ? DatasetReviewStatus.NOT_REQUIRED : reviewStatus;
    }

    @PrePersist
    void onCreate() {
        if (kind == null) {
            kind = DatasetVersionKind.SOURCE;
        }
        if (reviewStatus == null) {
            reviewStatus = DatasetReviewStatus.NOT_REQUIRED;
        }
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        if (kind == null) {
            kind = DatasetVersionKind.SOURCE;
        }
        if (reviewStatus == null) {
            reviewStatus = DatasetReviewStatus.NOT_REQUIRED;
        }
        updatedAt = Instant.now();
    }
}
