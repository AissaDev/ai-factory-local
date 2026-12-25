package com.aifactory.repository.dataset;

import com.aifactory.domain.dataset.DatasetPreparation;
import com.aifactory.domain.dataset.DatasetPreparationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetPreparationRepository extends JpaRepository<DatasetPreparation, UUID> {

    Optional<DatasetPreparation> findByIdAndSourceVersion_Dataset_Project_Id(UUID id, UUID projectId);

    List<DatasetPreparation> findAllBySourceVersion_IdOrderByCreatedAtDesc(UUID sourceVersionId);

    List<DatasetPreparation> findAllByStatusOrderByCreatedAtAsc(DatasetPreparationStatus status);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update DatasetPreparation preparation "
            + "set preparation.status = :running, preparation.startedAt = :now, "
            + "preparation.updatedAt = :now, preparation.version = preparation.version + 1 "
            + "where preparation.id = :id and preparation.status = :queued")
    int claimQueued(
            @Param("id") UUID id,
            @Param("queued") DatasetPreparationStatus queued,
            @Param("running") DatasetPreparationStatus running,
            @Param("now") Instant now
    );

    @Query("select preparation.sourceVersion.storageKey from DatasetPreparation preparation where preparation.id = :id")
    Optional<String> findSourceStorageKeyByPreparationId(@Param("id") UUID id);

    @Query("select preparation from DatasetPreparation preparation "
            + "join fetch preparation.sourceVersion source "
            + "join fetch source.dataset dataset "
            + "join fetch dataset.project "
            + "where preparation.id = :id")
    Optional<DatasetPreparation> findWithSourceById(@Param("id") UUID id);
}
