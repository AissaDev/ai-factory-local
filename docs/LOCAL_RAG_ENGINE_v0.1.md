# RAG local — V0.1

## Périmètre

Ce premier incrément réalise une recherche sémantique locale sur les versions de datasets déjà enregistrées :

- extraction de texte CSV, JSON, JSONL, TXT, Markdown et PDF (PDF texte seulement, sans OCR) ;
- découpage en segments avec chevauchement ;
- embeddings par Ollama ;
- stockage des vecteurs et métadonnées dans Qdrant ;
- recherche vectorielle avec filtrage par projet et par IDs d'index réussis ;
- retour des passages récupérés avec fichier, version, segment et localisateur de source.

**Ce composant ne génère pas encore de réponse en langage naturel.** Il retourne les passages pertinents ; une étape de génération/RAG avec LLM et citations devra être ajoutée séparément.

## Démarrage local

Les services sont publiés uniquement sur l'interface loopback de la machine hôte et disposent de volumes persistants :

```bash
docker compose up -d
```

Sous PowerShell :

```powershell
docker compose up -d
ollama pull embeddinggemma
```

Téléchargez ensuite le modèle d'embedding une seule fois :

```bash
ollama pull embeddinggemma
```

Installez les dépendances Python de base pour le support PDF :

```bash
python -m pip install -r ai-engine/requirements-core.txt
```

Le backend utilise les valeurs suivantes par défaut :

| Variable | Valeur par défaut | Rôle |
|---|---|---|
| `AIFACTORY_RAG_EMBEDDING_MODEL` | `embeddinggemma` | Modèle Ollama d'embedding |
| `OLLAMA_HOST` | `http://127.0.0.1:11434` | API Ollama locale |
| `QDRANT_URL` | `http://127.0.0.1:6333` | API Qdrant locale |
| `QDRANT_API_KEY` | vide | Clé Qdrant si la configuration l'exige |
| `AIFACTORY_RAG_ALLOW_REMOTE_SERVICES` | `false` | Refuse les endpoints non-loopback par défaut |
| `AIFACTORY_RAG_INDEX_TIMEOUT_SECONDS` | `600` | Délai maximal d'indexation |
| `AIFACTORY_RAG_QUERY_TIMEOUT_SECONDS` | `60` | Délai maximal de recherche |

Pour une première mise en route, gardez Ollama et Qdrant sur la même machine que le backend, avec `AIFACTORY_RAG_ALLOW_REMOTE_SERVICES=false`. L'activation de services distants demande un choix explicite : `true`. Dans ce cas, protégez le transport avec TLS, authentification, réseau privé et règles de pare-feu adaptées ; le contenu et les questions peuvent être transmis à ces endpoints.

## API

Toutes les routes sont sous le périmètre projet. En mode `oidc`, elles requièrent un bearer token et passent par le contrôle du propriétaire du projet.

### Indexer une version

`POST /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/rag-indexes`

Retourne `202 Accepted` et un identifiant persistant. Le worker :
1. résout le fichier via la clé de stockage interne du dataset ;
2. extrait et découpe le texte ;
3. demande les embeddings à Ollama ;
4. crée une collection Qdrant de dimension correspondant au modèle réellement retourné ;
5. enregistre les segments avec le projet, le dataset, la version, le SHA-256, le nom de fichier et le localisateur de source ;
6. passe l'index à `SUCCEEDED` uniquement après la confirmation des écritures.

Un index en échec ou interrompu n'est pas inclus dans les recherches. Les versions `PREPARED` sont refusées tant qu'elles n'ont pas reçu une approbation humaine.

### Suivre un index

- `GET /api/projects/{projectId}/rag-indexes/{indexId}`
- `GET /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/rag-indexes`

États : `QUEUED`, `RUNNING`, `SUCCEEDED`, `FAILED`, `TIMED_OUT`.

### Rechercher

`POST /api/projects/{projectId}/rag-search`

Exemple de corps :

```json
{
  "query": "Où sont stockées les données clients ?",
  "limit": 5
}
```

La recherche génère un embedding local de la question et interroge Qdrant. Le filtre inclut toujours l'identifiant du projet et la liste des index marqués `SUCCEEDED`. Les résultats retournent le texte du segment et sa référence documentaire ; aucune donnée d'un autre projet ne doit pouvoir apparaître dans ce périmètre.

## Structure et références de source

Les segments sont découpés à environ 2 000 caractères, avec un chevauchement d'environ 250 caractères. Les localisateurs sont :
- CSV : numéro de ligne source ;
- JSON / JSONL : pointeur ou numéro de ligne ;
- TXT / Markdown : numéro de ligne ;
- PDF : numéro de page avec texte extractible.

Les payloads Qdrant conservent le contenu du segment pour permettre le retour des passages sources. Les données restent donc dans le stockage local configuré tant que les endpoints Ollama/Qdrant sont locaux.

## Isolation et confidentialité

- Les collections sont distinctes par projet et modèle d'embedding.
- Le payload Qdrant porte `project_id` et `index_id`.
- Chaque requête de recherche filtre explicitement `project_id` et les index réussis du projet.
- Les scripts sont lancés avec des arguments fixes par `ProcessBuilder`, sans shell ni commande fournie par le LLM.
- Le chemin source vient du stockage géré par le backend, jamais d'un chemin transmis par le navigateur.
- Les endpoints non-loopback sont refusés sauf opt-in explicite.
- Docker Compose lie les ports Ollama/Qdrant à `127.0.0.1`, avec des volumes persistants.

Le RAG n'est pas un mécanisme d'anonymisation : les textes des segments sont présents dans Qdrant. La classification de sécurité de la version est conservée. N'indexez que des données pour lesquelles vous disposez d'une autorisation et protégez le stockage local, les sauvegardes et l'accès à la machine.

## Limites de cette tranche

- Pas d'OCR ; les pages PDF scannées sans couche texte ne produisent pas de segments.
- Pas de génération de réponse par LLM, de prompt système, de vérification des citations ou de garde-fous contre les instructions hostiles présentes dans les documents.
- Pas de suppression/unindexation ni de gestion automatique du cycle de vie des anciennes versions.
- Pas de recherche hybride BM25 + vectorielle ou de reranking.
- Pas de tests de performance ni de qualification GPU/CPU sur les modèles d'embedding.
- Le déploiement avec un IdP réel et des endpoints distants n'est pas qualifié ici.
