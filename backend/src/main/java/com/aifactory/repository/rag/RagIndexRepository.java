package com.aifactory.repository.rag;

import com.aifactory.domain.rag.RagIndex;
import com.aifactory.domain.rag.RagIndexStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RagIndexRepository extends JpaRepository<RagIndex, UUID> {

    @EntityGraph(attributePaths = {"project", "datasetVersion", "datasetVersion.dataset"})
    @Override
    @EntityGraph(attributePaths = {"project", "datasetVersion", "datasetVersion.dataset"})
    Optional<RagIndex> findById(UUID id);

    @EntityGraph(attributePaths = {"datasetVersion", "datasetVersion.dataset"})
    List<RagIndex> findAllByProject_IdAndEmbeddingModelAndStatusOrderByCreatedAtDesc(
            UUID projectId,
            String embeddingModel,
            RagIndexStatus status
    );

    List<RagIndex> findAllByDatasetVersion_IdOrderByCreatedAtDesc(UUID datasetVersionId);

    List<RagIndex> findAllByStatusOrderByCreatedAtAsc(RagIndexStatus status);

    Optional<RagIndex> findByIdAndProject_Id(UUID id, UUID projectId);
}
