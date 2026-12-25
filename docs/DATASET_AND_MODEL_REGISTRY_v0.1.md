# Dataset & Base Model Registry — Incrément v0.1

## Objectif

Remplacer les références libres de dataset et de modèle par des ressources enregistrées dans le projet. Une production ne peut utiliser qu'une version de dataset et un modèle enregistrés dans le même projet.

## Dataset Studio : import local versionné

### Formats acceptés

CSV, JSON, JSONL, TXT, Markdown et PDF. La limite du prototype est de 50 Mo par fichier.

Le service :
- refuse les fichiers vides et les extensions non autorisées ;
- ne réutilise jamais le chemin ou le nom fourni comme chemin de stockage ;
- enregistre chaque fichier sous une clé générée à partir des UUID du projet et de la version ;
- calcule une empreinte SHA-256 ;
- conserve les métadonnées et le fichier localement ;
- ne renvoie jamais au navigateur la clé de stockage interne.

Le contrôle par extension ne remplace pas une inspection approfondie du contenu. L'extraction du texte, le scan antivirus, le profilage et la validation métier du contenu feront partie du Data Preparation pipeline.

### Créer un dataset et sa première version

`POST /api/projects/{projectId}/datasets` (multipart/form-data)

Champs :
- `name` : obligatoire ;
- `description` : facultatif ;
- `dataClassification` : facultatif, hérite du projet ;
- `file` : obligatoire.

Exemple cURL :

```bash
curl -X POST http://localhost:8080/api/projects/PROJECT_ID/datasets \
  -F "name=FAQ clients" \
  -F "description=Questions et réponses approuvées" \
  -F "dataClassification=INTERNAL" \
  -F "file=@faq.csv"
```

La réponse inclut le dataset et `latestVersion` : identifiant UUID, numéro, nom d'origine, MIME déclaré, taille, SHA-256 et date. La clé de stockage interne n'est pas exposée.

### Créer une version ultérieure

`POST /api/projects/{projectId}/datasets/{datasetId}/versions` (multipart/form-data, champ `file`).

Les versions sont immuables et numérotées à partir de 1. Une nouvelle version écrit un nouveau fichier et ne remplace pas l'ancienne.

### Consulter les datasets et leurs versions

- `GET /api/projects/{projectId}/datasets`
- `GET /api/projects/{projectId}/datasets/{datasetId}/versions`

Le niveau de classification d'un dataset ne peut pas être inférieur au niveau par défaut du projet.

### Stockage

Par défaut, le stockage est local sous `backend/data/datasets` quand le backend est lancé depuis son répertoire. La variable `AIFACTORY_DATASETS_PATH` permet de changer le répertoire racine. Les fichiers ne sont pas ajoutés à Git.

L'écriture d'un fichier est compensée en cas d'échec ou de rollback de la transaction de métadonnées.

## Model Hub : registre de modèles de base

### Enregistrer un modèle

`POST /api/projects/{projectId}/models`

Exemple Hugging Face :

```json
{
  "displayName": "Mistral Base",
  "modelReference": "hf://org/model-name",
  "sourceType": "HUGGING_FACE",
  "licenseIdentifier": "Apache-2.0"
}
```

Préfixes acceptés :
- `HUGGING_FACE` : `hf://...`
- `OLLAMA` : `ollama://...`
- `LOCAL_DIRECTORY` : `local://...`

La référence est unique dans le projet. La ressource prend le statut `REGISTERED`.

**Registered ne signifie pas téléchargé, disponible, compatible ou approuvé juridiquement.** La vérification du catalogue fournisseur, l'inspection de licence, la détection du runtime local et le préflight matériel seront livrés dans un incrément ultérieur.

### Lister les modèles

`GET /api/projects/{projectId}/models`

## Lien avec ProductionRun

Une production accepte :
- un `datasetVersionId` existant dans le projet ;
- une `baseModelReference` enregistrée dans le projet ;
- l'un ou les deux pour la stratégie `AUTO`.

Les stratégies explicites `FINE_TUNING`, `RAG` et `HYBRID` exigent les deux ressources. Un identifiant inconnu ou appartenant à un autre projet renvoie `404`.

La classification effective d'une production ne peut pas être inférieure à celle du projet ni à celle de son dataset. Les données CONFIDENTIAL/RESTRICTED restent en LOCAL_ONLY.

## Limites de l'incrément

- Pas encore d'extraction CSV/JSON/PDF ni de détection de données personnelles à l'import.
- Pas de scan antivirus ni de validation sémantique du dataset.
- Pas de téléchargement, de vérification de disponibilité ou de test d'inférence des modèles.
- Pas encore d'appel aux IA enseignantes, de fine-tuning, de RAG ou de déploiement.
- Pas encore d'authentification, d'autorisations utilisateur ou d'isolation multi-tenant : ce prototype reste à usage local contrôlé et ne doit pas être exposé directement à des clients.
- La création concurrente de versions est protégée par un verrouillage pessimiste du dataset pendant l'allocation du numéro et une contrainte unique (dataset_id, version_number). Une stratégie de reprise automatique en cas de contention pourra être ajoutée si la charge le nécessite.

## Tests attendus

- Upload, métadonnées, SHA-256 et versions successives ;
- extension interdite et fichier vide ;
- classification dataset/projet non déclassable ;
- enregistrement et unicité du modèle ;
- références de dataset/modèle existantes et appartenant au projet ;
- blocage du mode distant pour les données sensibles.
