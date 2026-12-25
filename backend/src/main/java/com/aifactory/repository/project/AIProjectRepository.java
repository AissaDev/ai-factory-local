package com.aifactory.repository.project;

import com.aifactory.domain.project.AIProject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AIProjectRepository extends JpaRepository<AIProject, UUID> {

    List<AIProject> findAllByOrderByCreatedAtDesc();

    List<AIProject> findAllByOwnerSubjectOrderByCreatedAtDesc(String ownerSubject);

    Optional<AIProject> findByIdAndOwnerSubject(UUID id, String ownerSubject);

    boolean existsByIdAndOwnerSubject(UUID id, String ownerSubject);
}
