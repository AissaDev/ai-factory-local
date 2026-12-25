package com.aifactory.repository.project;

import com.aifactory.domain.project.AIProject;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AIProjectRepository extends JpaRepository<AIProject, UUID> {

    List<AIProject> findAllByOrderByCreatedAtDesc();
}
