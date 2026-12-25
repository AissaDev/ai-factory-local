package com.aifactory.repository.production;

import com.aifactory.domain.production.ProductionRun;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductionRunRepository extends JpaRepository<ProductionRun, UUID> {

    List<ProductionRun> findAllByProject_IdOrderByCreatedAtDesc(UUID projectId);

    Optional<ProductionRun> findByIdAndProject_Id(UUID id, UUID projectId);
}
