package com.aifactory.config;

import com.aifactory.repository.project.AIProjectRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@Component
@org.springframework.context.annotation.Profile("oidc")
public class ProjectOwnershipInterceptor implements HandlerInterceptor {

    private final AIProjectRepository projectRepository;

    public ProjectOwnershipInterceptor(AIProjectRepository projectRepository) {
        this.projectRepository = projectRepository;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) throws IOException {
        Object rawVariables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(rawVariables instanceof Map<?, ?> variables) || !variables.containsKey("projectId")) {
            return true;
        }

        Object rawProjectId = variables.get("projectId");
        Object rawSubject = currentSubject();
        if (!(rawProjectId instanceof String projectIdText)
                || !(rawSubject instanceof String subject)) {
            response.sendError(HttpStatus.NOT_FOUND.value());
            return false;
        }

        UUID projectId;
        try {
            projectId = UUID.fromString(projectIdText);
        } catch (IllegalArgumentException exception) {
            response.sendError(HttpStatus.NOT_FOUND.value());
            return false;
        }

        if (!projectRepository.existsByIdAndOwnerSubject(projectId, subject)) {
            // Return 404 to avoid disclosing whether another tenant's project exists.
            response.sendError(HttpStatus.NOT_FOUND.value());
            return false;
        }
        return true;
    }

    private String currentSubject() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()
                || "anonymousUser".equals(authentication.getPrincipal())) {
            return null;
        }
        return authentication.getName();
    }
}
