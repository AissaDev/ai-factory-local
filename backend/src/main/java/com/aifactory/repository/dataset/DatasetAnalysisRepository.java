package com.aifactory.repository.dataset;

import com.aifactory.domain.dataset.DatasetAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.aifactory.domain.dataset.DatasetAnalysisStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetAnalysisRepository extends JpaRepository<DatasetAnalysis, UUID> {

    Optional<DatasetAnalysis> findByIdAndDatasetVersion_Dataset_Project_Id(UUID id, UUID projectId);

    @Query("select analysis from DatasetAnalysis analysis join fetch analysis.datasetVersion where analysis.id = :id")
    Optional<DatasetAnalysis> findWithDatasetVersionById(@Param("id") UUID id);

    List<DatasetAnalysis> findAllByDatasetVersion_IdOrderByCreatedAtDesc(UUID datasetVersionId);

    List<DatasetAnalysis> findAllByStatusOrderByCreatedAtAsc(DatasetAnalysisStatus status);
}
