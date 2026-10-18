# 🚀 AI Factory Local (`ai-factory-local`)

Plateforme industrielle locale d'intelligence artificielle conçue pour l'orchestration, l'entraînement sécurisé de modèles de langage (Fine-Tuning LoRA), la vectorisation RAG et l'anonymisation stricte des données (conformité RGPD), le tout 100% hors-ligne.

---

## 🏗️ Architecture du Monorepo

Le projet est structuré sous forme de monorepo modulaire :

```text
ai-factory-local/
├── .github/
│   └── workflows/
│       └── ci.yml                 # Pipeline CI/CD GitHub Actions
├── backend/                       # API Spring Boot (Java 17)
│   ├── src/
│   └── pom.xml
├── frontend/                      # Interface React & Vite (Tailwind CSS)
│   ├── src/
│   ├── package.json
│   └── vite.config.js
├── ai-engine/                     # Moteur Python (Fine-Tuning & RGPD)
│   ├── pii_anonymizer.py
│   └── training_simulator.py
└── docker-compose.yml             # Infrastructure locale (Ollama & Qdrant)
🛠️ Stack Technologique
Frontend : React 18, Vite, Tailwind CSS, Lucide Icons, Recharts.

Backend : Java 17, Spring Boot 3, Spring AI, Serveurs MCP (Model Context Protocol).

Moteur IA & Data : Python, scripts de masquage PII/RGPD, simulation LoRA.

Infrastructure : Docker, Ollama (Inférence locale), Qdrant (Base de données vectorielle).

⚙️ Prérequis
Assure-toi d'avoir installé les outils suivants sur ta machine :

Java Development Kit (JDK) 17+

Node.js (v18+) & npm

Python (v3.10+)

Docker & Docker Compose

🚀 Guide de Démarrage Rapide
1. Lancer l'infrastructure locale (Docker)
Démarre les conteneurs Ollama et Qdrant pour la vectorisation et l'inférence :

Bash
docker-compose up -d
2. Démarrer le Backend (Spring Boot)
Va dans le dossier backend et lance l'application :

Bash
cd backend
mvn spring-boot:run
(Le serveur s'exécutera sur http://localhost:8080)

3. Démarrer le Frontend (React / Vite)
Ouvre un nouveau terminal, place-toi dans le dossier frontend, installe les dépendances et lance le serveur de développement :

Bash
cd frontend
npm install
npm run dev -- --force
(L'interface utilisateur sera accessible sur http://localhost:5173)

🔒 Conformité RGPD & Sécurité
100% Offline : Aucune donnée sensible ne quitte l'infrastructure locale de l'entreprise.

Masquage PII : Le moteur Python intégré détecte et masque automatiquement les données personnelles (noms, emails, numéros de téléphone) avant l'ingestion ou l'entraînement.

📄 Licence
Ce projet est développé sous licence propriétaire interne pour l'usine logicielle locale.
