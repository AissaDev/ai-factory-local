package com.aifactory.controller;

import com.aifactory.domain.project.AIProject;
import com.aifactory.repository.project.AIProjectRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("oidc")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:aifactory-security-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.h2.console.enabled=false",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.example.test",
        "aifactory.security.oidc.audience=aifactory-api",
        "aifactory.storage.datasets-path=target/security-test-datasets"
})
class ProjectSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AIProjectRepository projectRepository;

    @MockBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void cleanDatabase() {
        projectRepository.deleteAll();
    }

    @Test
    void rejectsUnauthenticatedApiRequests() throws Exception {
        mockMvc.perform(get("/api/projects"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void scopesProjectListingAndDetailsToTheJwtSubject() throws Exception {
        String projectId = createProject("alice");

        mockMvc.perform(get("/api/projects/{projectId}", projectId)
                        .with(jwt().jwt(token -> token.subject("alice"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Project alice"))
                .andExpect(jsonPath("$.ownerSubject").doesNotExist());

        mockMvc.perform(get("/api/projects/{projectId}", projectId)
                        .with(jwt().jwt(token -> token.subject("bob"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/projects")
                        .with(jwt().jwt(token -> token.subject("bob"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        AIProject stored = projectRepository.findById(java.util.UUID.fromString(projectId)).orElseThrow();
        assertThat(stored.getOwnerSubject()).isEqualTo("alice");
    }

    @Test
    void blocksCrossProjectNestedRoutesBeforeControllerAccess() throws Exception {
        String projectId = createProject("alice");

        mockMvc.perform(get("/api/projects/{projectId}/datasets", projectId)
                        .with(jwt().jwt(token -> token.subject("bob"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/projects/{projectId}/datasets", projectId)
                        .with(jwt().jwt(token -> token.subject("alice"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/projects/{projectId}/rag-search", projectId)
                        .with(jwt().jwt(token -> token.subject("bob")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "Données internes",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/projects/{projectId}/rag-search", projectId)
                        .with(jwt().jwt(token -> token.subject("alice")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "Données internes",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hits.length()").value(0));

        mockMvc.perform(post("/api/projects/{projectId}/rag-answer", projectId)
                        .with(jwt().jwt(token -> token.subject("bob")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "Données internes",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/projects/{projectId}/rag-answer", projectId)
                        .with(jwt().jwt(token -> token.subject("alice")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "query": "Données internes",
                                  "limit": 5
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.grounded").value(false))
                .andExpect(jsonPath("$.citations.length()").value(0));
    }

    private String createProject(String subject) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/projects")
                        .with(jwt().jwt(token -> token.subject(subject)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Project %s",
                                  "description": "Owned project"
                                }
                                """.formatted(subject)))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode project = objectMapper.readTree(result.getResponse().getContentAsString());
        return project.get("id").asText();
    }
}
