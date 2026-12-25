package com.aifactory.domain.dataset;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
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

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private DatasetVersion(
            UUID id,
            Dataset dataset,
            int versionNumber,
            String originalFileName,
            String contentType,
            long fileSizeBytes,
            String sha256,
            String storageKey
    ) {
        this.id = id;
        this.dataset = dataset;
        this.versionNumber = versionNumber;
        this.originalFileName = originalFileName;
        this.contentType = contentType;
        this.fileSizeBytes = fileSizeBytes;
        this.sha256 = sha256;
        this.storageKey = storageKey;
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
                storageKey
        );
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
