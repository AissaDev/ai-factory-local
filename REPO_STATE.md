# 📂 État du Répertoire du Projet - Sat Oct 17 11:49:51     2026

## 🌲 Arborescence des Fichiers
```
.
./ai-engine
./ai-engine/requirements.txt
./ai-engine/scripts
./ai-engine/scripts/anonymize_pii.py
./backend
./backend/pom.xml
./backend/src
./backend/src/main
./backend/src/main/java
./backend/src/main/resources
./docker-compose.yml
./frontend
./frontend/package.json
./frontend/src
./frontend/src/App.jsx
./frontend/src/components
./inspect_repo.sh
./REPO_STATE.md
```

## 📄 Contenu des Fichiers Source
### 📂 File: `./.github/workflows/ci.yml`
```
name: AI-Factory CI/CD

on:
  push:
    branches: [ main, "temp/*", "feature/*" ]
  pull_request:
    branches: [ main ]

jobs:
  build-backend:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          java-version: '17'
          distribution: 'temurin'
      - name: Build Backend with Maven
        run: mvn clean package -DskipTests
        working-directory: ./backend

  build-frontend:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - name: Setup Node.js
        uses: actions/setup-node@v4
        with:
          node-version: '18'
      - name: Install and Build Frontend
        run: |
          npm install
          npm run build
        working-directory: ./frontend
```

### 📂 File: `./ai-engine/scripts/anonymize_pii.py`
```
import re

def anonymize_text(text: str) -> str:
    text = re.sub(r'\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Z|a-z]{2,}\b', '[EMAIL_ANONYMISE]', text)
    text = re.sub(r'(?:(?:\+|00)33|0)\s*[1-9](?:[\s.-]*\d{2}){4}', '[TELEPHONE_ANONYMISE]', text)
    return text

if __name__ == "__main__":
    sample = "Bonjour, contactez Jean Dupont au 0612345678 ou jean.dupont@entreprise.fr"
    print("Résultat :", anonymize_text(sample))
```

### 📂 File: `./backend/pom.xml`
```
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" 
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.2.4</version>
        <relativePath/>
    </parent>

    <groupId>com.aifactory</groupId>
    <artifactId>ai-factory-backend</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <name>ai-factory-backend</name>
    <description>Backend d'Industrialisation et Entraînement Local de Modèles IA</description>

    <properties>
        <java.version>17</java.version>
        <spring-ai.version>0.8.1</spring-ai.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-websocket</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>com.h2database</groupId>
            <artifactId>h2</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-ollama-spring-boot-starter</artifactId>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.ai</groupId>
                <artifactId>spring-ai-bom</artifactId>
                <version>${spring-ai.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <excludes>
                        <exclude>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </exclude>
                    </excludes>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
```

### 📂 File: `./backend/src/main/java/com/aifactory/AiFactoryApplication.java`
```
package com.aifactory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AiFactoryApplication {
    public static void main(String[] args) {
        SpringApplication.run(AiFactoryApplication.class, args);
    }
}
```

### 📂 File: `./backend/src/main/java/com/aifactory/config/WebConfig.java`
```
package com.aifactory.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins("http://localhost:3000", "http://localhost:5173")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true);
    }
}
```

### 📂 File: `./backend/src/main/java/com/aifactory/controller/TrainingController.java`
```
package com.aifactory.controller;

import com.aifactory.model.ModelJob;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/training")
public class TrainingController {

    @GetMapping("/jobs")
    public ResponseEntity<List<ModelJob>> getAllJobs() {
        ModelJob mockJob = ModelJob.builder()
                .id(1L)
                .name("Neural_Optim_v3")
                .baseModel("Llama-3-8B")
                .datasetPath("/data/company_docs.csv")
                .trainingType("FINE_TUNING")
                .status("RUNNING")
                .currentLoss(0.042)
                .accuracy(98.6)
                .currentEpoch(8)
                .totalEpochs(25)
                .createdAt(LocalDateTime.now())
                .build();

        return ResponseEntity.ok(List.of(mockJob));
    }
}
```

### 📂 File: `./backend/src/main/java/com/aifactory/model/ModelJob.java`
```
package com.aifactory.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "model_jobs")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ModelJob {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;
    private String baseModel;
    private String datasetPath;
    private String trainingType;
    private String status;

    private Double currentLoss;
    private Double accuracy;
    private Integer currentEpoch;
    private Integer totalEpochs;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
```

### 📂 File: `./backend/src/main/resources/application.yml`
```
server:
  port: 8080

spring:
  application:
    name: ai-factory-backend
  datasource:
    url: jdbc:h2:mem:aifactorydb;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
    driverClassName: org.h2.Driver
    username: sa
    password: 
  h2:
    console:
      enabled: true
      path: /h2-console
  ai:
    ollama:
      base-url: ${OLLAMA_HOST:http://localhost:11434}
      chat:
        options:
          model: llama3
          temperature: 0.7

mcp:
  server:
    name: "AI-Factory-Local-MCP"
    version: "1.0.0"
    enabled: true
```

### 📂 File: `./docker-compose.yml`
```
version: '3.8'

services:
  ollama:
    image: ollama/ollama:latest
    container_name: ai_factory_ollama
    ports:
      - "11434:11434"
    restart: unless-stopped

  qdrant:
    image: qdrant/qdrant:latest
    container_name: ai_factory_qdrant
    ports:
      - "6333:6333"
    restart: unless-stopped
```

### 📂 File: `./frontend/package.json`
```
{
  "name": "ai-factory-frontend",
  "private": true,
  "version": "1.0.0",
  "type": "module",
  "scripts": {
    "dev": "vite",
    "build": "vite build"
  },
  "dependencies": {
    "lucide-react": "^1.16.0",
    "react": "^18.2.0",
    "react-dom": "^18.2.0"
  },
  "devDependencies": {
    "@vitejs/plugin-react": "^4.2.1",
    "autoprefixer": "^10.4.19",
    "postcss": "^8.4.38",
    "tailwindcss": "^3.4.1",
    "vite": "^5.1.6"
  }
}
```

### 📂 File: `./frontend/src/App.jsx`
```
import React, { useState, useEffect } from 'react';

export default function App() {
  const [jobs, setJobs] = useState([]);

  useEffect(() => {
    fetch('http://localhost:8080/api/training/jobs')
      .then(res => res.json())
      .then(data => setJobs(data))
      .catch(err => console.error("Erreur de connexion Backend:", err));
  }, []);

  return (
    <div style={{ padding: '2rem', fontFamily: 'sans-serif' }}>
      <h1>🤖 AI Factory - Dashboard Local</h1>
      <p>Statut du système : <strong>En ligne</strong></p>
      <h2>Jobs d'Entraînement :</h2>
      <ul>
        {jobs.map(j => (
          <li key={j.id}>{j.name} - {j.baseModel} - Status: {j.status}</li>
        ))}
      </ul>
    </div>
  );
}
```

