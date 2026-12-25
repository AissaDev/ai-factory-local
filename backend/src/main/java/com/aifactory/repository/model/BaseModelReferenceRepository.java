package com.aifactory.repository.model;

import com.aifactory.domain.model.BaseModelReference;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BaseModelReferenceRepository extends JpaRepository<BaseModelReference, UUID> {

    List<BaseModelReference> findAllByProject_IdOrderByCreatedAtDesc(UUID projectId);

    Optional<BaseModelReference> findByProject_IdAndModelReference(UUID projectId, String modelReference);
}
