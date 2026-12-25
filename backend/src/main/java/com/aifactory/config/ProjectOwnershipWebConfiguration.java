package com.aifactory.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@Profile("oidc")
public class ProjectOwnershipWebConfiguration implements WebMvcConfigurer {

    private final ProjectOwnershipInterceptor projectOwnershipInterceptor;

    public ProjectOwnershipWebConfiguration(ProjectOwnershipInterceptor projectOwnershipInterceptor) {
        this.projectOwnershipInterceptor = projectOwnershipInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(projectOwnershipInterceptor)
                .addPathPatterns("/api/projects/**");
    }
}
