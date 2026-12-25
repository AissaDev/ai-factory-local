package com.aifactory.repository.dataset;

import com.aifactory.domain.dataset.Dataset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetRepository extends JpaRepository<Dataset, UUID> {

    List<Dataset> findAllByProject_IdOrderByCreatedAtDesc(UUID projectId);

    Optional<Dataset> findByIdAndProject_Id(UUID id, UUID projectId);
}
