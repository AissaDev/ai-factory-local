package com.aifactory.repository.dataset;

import com.aifactory.domain.dataset.DatasetAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetAnalysisRepository extends JpaRepository<DatasetAnalysis, UUID> {

    Optional<DatasetAnalysis> findByIdAndDatasetVersion_Dataset_Project_Id(UUID id, UUID projectId);

    List<DatasetAnalysis> findAllByDatasetVersion_IdOrderByCreatedAtDesc(UUID datasetVersionId);
}
