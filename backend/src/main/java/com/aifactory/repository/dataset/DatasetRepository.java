package com.aifactory.repository.dataset;

import com.aifactory.domain.dataset.Dataset;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetRepository extends JpaRepository<Dataset, UUID> {

    List<Dataset> findAllByProject_IdOrderByCreatedAtDesc(UUID projectId);

    Optional<Dataset> findByIdAndProject_Id(UUID id, UUID projectId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select dataset from Dataset dataset where dataset.id = :datasetId and dataset.project.id = :projectId")
    Optional<Dataset> findByIdAndProject_IdForUpdate(
            @Param("datasetId") UUID datasetId,
            @Param("projectId") UUID projectId
    );
}
