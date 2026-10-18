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
