package com.aifactory.service.project;

import com.aifactory.api.project.CreateProjectRequest;
import com.aifactory.api.project.ProjectResponse;
import com.aifactory.domain.project.AIProject;
import com.aifactory.domain.project.DataClassification;
import com.aifactory.domain.project.TeacherDataPolicy;
import com.aifactory.repository.project.AIProjectRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ProjectService {

    private final AIProjectRepository projectRepository;

    public ProjectService(AIProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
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
                classification
        );

        return ProjectResponse.from(projectRepository.save(project));
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> findAll() {
        return projectRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(ProjectResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProjectResponse findById(UUID projectId) {
        return projectRepository.findById(projectId)
                .map(ProjectResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Projet introuvable : " + projectId
                ));
    }

    public static boolean isRestricted(DataClassification classification) {
        return classification == DataClassification.CONFIDENTIAL
                || classification == DataClassification.RESTRICTED;
    }
}
