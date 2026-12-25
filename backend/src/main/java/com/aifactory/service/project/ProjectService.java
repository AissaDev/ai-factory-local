package com.aifactory.service.project;

import com.aifactory.api.project.CreateProjectRequest;
import com.aifactory.api.project.ProjectResponse;
import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
import com.aifactory.repository.project.AIProjectRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ProjectService {

    private final AIProjectRepository projectRepository;
    private final boolean ownershipEnabled;

    public ProjectService(
            AIProjectRepository projectRepository,
            @Value("${aifactory.security.project-ownership-enabled:false}") boolean ownershipEnabled
    ) {
        this.projectRepository = projectRepository;
        this.ownershipEnabled = ownershipEnabled;
    }

    public ProjectResponse create(CreateProjectRequest request) {
        TeacherDataPolicy teacherPolicy = request.defaultTeacherDataPolicy() == null
                ? TeacherDataPolicy.LOCAL_ONLY
                : request.defaultTeacherDataPolicy();
        DataClassification classification = request.defaultDataClassification() == null
                ? DataClassification.INTERNAL
                : request.defaultDataClassification();

        if (isRestricted(classification) && teacherPolicy != TeacherDataPolicy.LOCAL_ONLY) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Les projets CONFIDENTIAL/RESTRICTED doivent utiliser la politique LOCAL_ONLY."
            );
        }

        AIProject project = AIProject.create(
                request.name().trim(),
                request.description() == null ? null : request.description().trim(),
                teacherPolicy,
                classification,
                currentOwnerSubject()
        );

        return ProjectResponse.from(projectRepository.save(project));
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> findAll() {
        List<AIProject> projects = ownershipEnabled
                ? projectRepository.findAllByOwnerSubjectOrderByCreatedAtDesc(currentOwnerSubject())
                : projectRepository.findAllByOrderByCreatedAtDesc();
        return projects.stream().map(ProjectResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ProjectResponse findById(UUID projectId) {
        var project = ownershipEnabled
                ? projectRepository.findByIdAndOwnerSubject(projectId, currentOwnerSubject())
                : projectRepository.findById(projectId);
        return project.map(ProjectResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Projet introuvable : " + projectId
                ));
    }

    private String currentOwnerSubject() {
        if (!ownershipEnabled) {
            return null;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentification OIDC requise.");
        }
        return authentication.getName();
    }

    public static boolean isRestricted(DataClassification classification) {
        return classification == DataClassification.CONFIDENTIAL
                || classification == DataClassification.RESTRICTED;
    }
}
