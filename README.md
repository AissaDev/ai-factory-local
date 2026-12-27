# AI Factory Local

[![CI](https://github.com/AissaDev/ai-factory-local/actions/workflows/ci.yml/badge.svg?branch=feature%2Fai-factory-local-v1)](https://github.com/AissaDev/ai-factory-local/actions/workflows/ci.yml) [![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-orange.svg)](LICENSE)

**AI Factory Local** est une plateforme local-first destinée à produire des modèles et assistants IA personnalisés à partir des datasets, documents et modèles existants de ses clients.

L'utilisateur peut piloter la production en langage naturel. Des IA enseignantes (GPT, Claude, Gemini ou modèles locaux) peuvent aider à analyser les besoins, préparer des exemples et évaluer les résultats. Le fine-tuning, l'indexation RAG et l'inférence du modèle cible sont exécutés dans l'environnement local lorsque les capacités matérielles et les licences le permettent.

> Le mode local est la politique par défaut. L'utilisation d'une IA enseignante distante est optionnelle et devra être soumise à une politique explicite de transfert de données. Le projet ne doit pas être décrit comme « 100 % hors ligne » lorsque des fournisseurs distants sont configurés.

## Vision et livrables

La plateforme prend en charge trois résultats distincts :

1. **Modèle fine-tuné** : modèle de base adapté par un véritable entraînement (LoRA/QLoRA), avec artefact et rapport.
2. **Assistant RAG** : modèle existant associé à une base documentaire indexée, une configuration de recherche et des sources citées. Le RAG seul ne modifie pas les poids du modèle.
3. **Solution hybride** : modèle adapté par fine-tuning et connecté à une base RAG versionnée.

Le copilote conversationnel permet à l'utilisateur d'enrichir les données, d'orienter le comportement visé, d'analyser les erreurs, de comparer des versions et de proposer de nouvelles expériences. Les actions qui ont un effet sont contrôlées par le backend et peuvent nécessiter une validation humaine.

## Documentation de référence

- [Architecture produit et technique v0.3](docs/AI_FACTORY_LOCAL_ARCHITECTURE_v0.3.md)
- [Audit initial du dépôt](docs/REPOSITORY_AUDIT_2026-12-25.md)
- [Contrat de développement autonome](AGENT_DEVELOPMENT_CONTRACT.md)
- [Registre des datasets et modèles v0.1](docs/DATASET_AND_MODEL_REGISTRY_v0.1.md)
- [Moteur de profilage local v0.1](docs/DATASET_PROFILE_ENGINE_v0.1.md)
- [Redaction ciblée et revue humaine v0.1](docs/DATASET_REDACTION_REVIEW_v0.1.md)
- [Dataset Studio React v0.1](docs/DATASET_STUDIO_FRONTEND_v0.1.md)
- [Moteur RAG local v0.1](docs/LOCAL_RAG_ENGINE_v0.1.md)
- [Génération de réponses RAG sourcées v0.1](docs/RAG_ANSWER_GENERATION_v0.1.md)
- [Sécurité OIDC et isolation des projets](docs/SECURITY_OIDC.md)
- [Licences des dépendances frontend](frontend/THIRD_PARTY_NOTICES.md)

## Architecture actuelle du monorepo

```text
ai-factory-local/
├── .github/workflows/ci.yml
├── backend/       # API Spring Boot / Java 17
├── frontend/      # React 18 / Vite / Tailwind
├── ai-engine/     # Scripts Python de préparation et d'entraînement
└── docker-compose.yml
```

Le choix de départ est un backend Spring Boot modulaire, un moteur Python séparé et des services locaux. Kafka, Kubernetes et les microservices distribués ne sont pas introduits avant qu'un besoin mesuré le justifie.

## État fonctionnel

Le dépôt est actuellement au stade de prototype. Certaines vues et opérations historiques sont encore des démonstrations. En particulier, le script `ai-engine/scripts/train_local.py` présent dans la base auditée simule des métriques et ne réalise pas un fine-tuning réel. Les données codées en dur dans l'interface ne doivent pas être interprétées comme des ressources existantes.

Consulter l'audit et la CI avant de considérer une fonctionnalité comme opérationnelle. Une fonctionnalité ne sera annoncée comme réelle qu'après implémentation et vérification de son exécution.

## Prérequis de développement

- JDK 17+
- Maven 3.9+
- Node.js 20+ et npm
- Python 3.11+
- Docker Desktop / Docker Engine pour les services locaux

Le fine-tuning GPU dépend du modèle choisi, de sa licence, de la mémoire GPU et du système. Sous Windows, WSL2/Linux peut être requis selon la pile PyTorch/quantification retenue. La compatibilité matérielle sera vérifiée avant tout lancement d'entraînement.

## Démarrage actuel

### Infrastructure locale

```bash
docker compose up -d
```

### Backend

```bash
cd backend
mvn spring-boot:run
```

### Frontend

```bash
cd frontend
cp .env.example .env.local # sous PowerShell : Copy-Item .env.example .env.local
npm ci
npm run dev
```

Laisser `VITE_OIDC_AUTHORITY` et `VITE_OIDC_CLIENT_ID` vides pour le développement local uniquement. Pour OIDC, les renseigner ensemble dans `.env.local` avec une application SPA publique configurée en Authorization Code + PKCE S256. Voir [docs/SECURITY_OIDC.md](docs/SECURITY_OIDC.md). Ne jamais mettre de secret client dans une variable `VITE_*`.

### Moteur Python local

Installer les dépendances légères requises pour le profilage PDF :

```bash
python -m pip install -r ai-engine/requirements-core.txt
```

Le backend lance le script fixe `ai-engine/scripts/profile_dataset.py` via l'exécutable défini par `AIFACTORY_PYTHON_EXECUTABLE`. Depuis le dossier `backend/`, le chemin par défaut `../ai-engine/scripts` est valide. Le délai de profilage est configurable avec `AIFACTORY_DATASET_PROFILE_TIMEOUT_SECONDS`.

### Tests Python disponibles

```bash
python -m pip install -r ai-engine/requirements-core.txt
python -m compileall -q ai-engine
python -m unittest discover -s ai-engine/tests -p "test_*.py" -v
```

La CI exécute les vérifications Maven, le build frontend et les tests Python.

## Parcours frontend disponibles

- Connexion OIDC configurable avec Authorization Code + PKCE, conservation de session dans `sessionStorage` et transmission du bearer token au backend.
- Consultation et création de projets via `/api/projects` ; en profil OIDC, le backend ne retourne que les projets appartenant au sujet authentifié.
- Dataset Studio connecté : import, versions immuables, téléchargement protégé, profilage asynchrone, redaction ciblée et revue humaine.
- RAG local : embeddings Ollama, index vectoriel Qdrant, recherche par projet et réponses générées par Ollama à partir des passages retrouvés, avec citations source vérifiées structurellement et abstention si les références sont absentes/incohérentes.
- Les vues fine-tuning et copilote restent des emplacements de prototype tant que leurs pipelines réels ne sont pas livrés. Les anciennes métriques d'entraînement simulées ne sont pas présentées comme des résultats réels.

## Registres locaux disponibles dans le prototype

- Projets et demandes de production persistés via l'API Spring Boot.
- Import local de datasets CSV, JSON, JSONL, TXT, Markdown et PDF (50 Mo maximum), avec versions immuables et empreinte SHA-256.
- Profilage asynchrone local de ces six formats, avec rapport structurel et détection heuristique indicative d'e-mails/téléphones (sans exposer les valeurs sources).
- Redaction locale ciblée d'e-mails et de téléphones français dans CSV/JSON/JSONL/TXT/Markdown, avec version candidate séparée, revue humaine obligatoire et conservation de la classification.
- Catalogue de références de modèles Hugging Face, Ollama et répertoires locaux. Le statut REGISTERED ne confirme pas encore le téléchargement ou la disponibilité du modèle.
- Création d'une ProductionRun uniquement avec des ressources dataset/modèle enregistrées dans le même projet.
- Demande asynchrone de profilage local via `POST /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/profile`, puis lecture du rapport via `GET /api/projects/{projectId}/dataset-analyses/{analysisId}`.

Les fichiers de datasets sont stockés sous `backend/data/datasets` par défaut (variable `AIFACTORY_DATASETS_PATH`) et exclus du dépôt Git. Le rapport de profilage est persisté sous forme d'analyse asynchrone. La détection PII est heuristique et n'est pas une anonymisation. La redaction ciblée ne traite que deux catégories et ne réduit jamais automatiquement la classification du dataset. Les limites et endpoints sont documentés dans les guides du registre et du moteur de profilage.

## Données et confidentialité

- Les données du client restent locales par défaut.
- Les clés API de fournisseurs enseignants ne doivent jamais être stockées dans Git ou exposées au navigateur.
- Toute transmission à un service distant doit être explicitement autorisée par la politique du projet.
- L'anonymisation automatique est une mesure de réduction du risque ; elle ne garantit pas à elle seule la conformité RGPD.
- Les datasets, configurations, prompts, évaluations et artefacts doivent être versionnés et traçables.

## Licence

Le code source original et la documentation de ce dépôt sont distribués sous **MIT + NO CLAUDE License (MITNC-1.0)**. Il s’agit d’une licence personnalisée « source-available », et non d’une licence Open Source approuvée par l’OSI. Consultez [LICENSE](LICENSE) et [NOTICE](NOTICE).

Cette licence ne s'étend pas automatiquement aux dépendances tierces, images de conteneurs, services externes, poids de modèles, datasets, corpus documentaires ou contenus fournis par les utilisateurs. Ces éléments conservent leurs licences, conditions d'utilisation, droits et restrictions respectifs. Vérifiez la licence de chaque modèle et dataset avant téléchargement, entraînement, redistribution ou déploiement.

## Statut de sécurité et limites de déploiement

AI Factory Local est un prototype expérimental, pas encore une distribution de production sécurisée. Le backend propose un profil OIDC/JWT avec contrôle du propriétaire de projet ; le profil local par défaut reste sans authentification et est lié à 127.0.0.1. Le frontend inclut un client OIDC Authorization Code + PKCE configurable via `frontend/.env.local`. Consultez [docs/SECURITY_OIDC.md](docs/SECURITY_OIDC.md) pour configurer l'IdP, le client SPA, l'audience API et CORS avant toute exposition réseau. N'utilisez pas de données sensibles réelles sans autorisation et mesures adaptées.

Consultez [SECURITY.md](SECURITY.md) pour le signalement privé des vulnérabilités et [CONTRIBUTING.md](CONTRIBUTING.md) pour les règles de contribution.

## Project discovery

AI Factory Local is a source-available, local-first AI development platform for preparing datasets, building retrieval-augmented generation (RAG) assistants and fine-tuning language models in a controlled environment. It combines a web interface, a Spring Boot backend and a Python AI engine, with optional remote teacher-model assistance governed by explicit data-transfer policies. The project is for developers and organizations exploring private AI, sovereign AI infrastructure, local LLM workflows, dataset profiling, model adaptation and on-premises AI applications.

<!-- search-discovery-summary -->
