package com.aifactory.repository.dataset;

import com.aifactory.domain.dataset.DatasetVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetVersionRepository extends JpaRepository<DatasetVersion, UUID> {

    List<DatasetVersion> findAllByDataset_IdOrderByVersionNumberDesc(UUID datasetId);

    Optional<DatasetVersion> findTopByDataset_IdOrderByVersionNumberDesc(UUID datasetId);

    Optional<DatasetVersion> findByIdAndDataset_Project_Id(UUID id, UUID projectId);
}
