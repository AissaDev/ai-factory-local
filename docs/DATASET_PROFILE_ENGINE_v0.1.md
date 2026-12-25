# Dataset Profile Engine — Incrément v0.1

## Objectif

Ajouter un vrai premier traitement local du contenu d'un dataset. Le moteur analyse la structure d'un fichier et produit un rapport exploitable avant toute préparation, anonymisation, transmission à une IA enseignante, indexation RAG ou fine-tuning.

Le profilage ne modifie jamais le fichier source et ne retourne aucune ligne/valeur d'origine dans son résultat.

## Formats

| Format | Informations calculées |
|---|---|
| CSV | Nombre d'enregistrements, nombre de colonnes, valeurs non vides/vides et type inféré par colonne |
| JSON | Nombre d'objets/éléments, clés principales et profil des champs |
| JSONL | Nombre de lignes JSON valides et profil des champs |
| TXT / Markdown | Caractères, mots et lignes |
| PDF | Nombre de pages, caractères/mots extraits et pages sans texte extractible |

Le PDF est traité avec `pypdf`. Aucun OCR n'est réalisé : un PDF constitué uniquement d'images pourra donc avoir des pages sans texte extractible.

## Détection indicative des données personnelles

Le moteur compte uniquement des occurrences correspondant à deux heuristiques :
- adresses e-mail ;
- numéros de téléphone français.

Le résultat indique explicitement `method=regex_heuristics` et ses limites. Il ne détecte pas les noms, adresses postales, IBAN, numéros de contrat, données médicales, données sensibles ou toutes les variantes possibles d'e-mail/téléphone.

**Ce profilage n'est pas une anonymisation et ne constitue pas une garantie de conformité RGPD.** Aucun appel réseau ni IA enseignante n'est effectué par ce traitement. Les valeurs sources ne figurent pas dans le rapport.

## API asynchrone

### Demander un profil

`POST /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/profile`

Le backend :
1. vérifie que le dataset et sa version appartiennent au projet ;
2. crée une ressource `DatasetAnalysis` persistée avec le statut `QUEUED` ;
3. lance le worker Python dans un pool borné ;
4. retourne `202 Accepted` et un identifiant permettant de suivre le traitement.

### Lire une analyse

`GET /api/projects/{projectId}/dataset-analyses/{analysisId}`

La réponse expose :
- l'identifiant de l'analyse et de la version de dataset ;
- le statut et les horodatages ;
- le rapport JSON lorsque l'analyse a réussi ;
- un message fonctionnel en cas d'échec (sans exposer de chemin système ni le contenu source).

### Historique par version

`GET /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/analyses`

Statuts :
- `QUEUED` : en attente dans le pool local ;
- `RUNNING` : traitement Python en cours ;
- `SUCCEEDED` : rapport généré et persisté ;
- `FAILED` : erreur de lecture, de format ou d'exécution ;
- `TIMED_OUT` : délai maximal dépassé.

## Contrat d'exécution Java ↔ Python

Le worker appelle un script fixe `profile_dataset.py` via `ProcessBuilder` avec une liste d'arguments ; aucun shell, aucune commande construite par un LLM et aucun chemin fourni par l'utilisateur ne sont exécutés.

Le chemin d'entrée vient uniquement de la clé de stockage interne associée à la version enregistrée. Il est résolu sous la racine de stockage et les liens symboliques sont refusés.

La sortie standard est contrôlée, doit être un objet JSON avec un schéma attendu et est limitée à 2 Mo. Le délai par défaut est de 120 secondes. L'exécuteur asynchrone est borné à deux workers et vingt tâches en attente.

## Configuration locale

Dans `backend/src/main/resources/application.yml` :

- `AIFACTORY_PYTHON_EXECUTABLE` : exécutable Python (défaut `python`) ;
- `AIFACTORY_AI_ENGINE_SCRIPTS_PATH` : répertoire des scripts (défaut `../ai-engine/scripts`, attendu si le backend est lancé depuis `backend/`) ;
- `AIFACTORY_DATASET_PROFILE_TIMEOUT_SECONDS` : délai de profilage en secondes (défaut 120) ;
- `AIFACTORY_DATASETS_PATH` : racine du stockage local des datasets.

Installer les dépendances légères du moteur :

```bash
python -m pip install -r ai-engine/requirements-core.txt
```

Le profilage CSV/JSON/JSONL/TXT/Markdown repose sur la bibliothèque standard ; la dépendance `pypdf` est utilisée pour le PDF.

## Tests

- Tests Python : formats CSV/JSON/JSONL/TXT/Markdown/PDF, fichier vide, extension invalide, JSONL invalide, détection indicative d'e-mail/téléphone et absence de valeurs sources dans le rapport.
- Tests d'intégration Spring Boot : upload d'un CSV, demande de profilage asynchrone, polling du statut, persistance du rapport et absence des valeurs e-mail/téléphone dans la réponse.
- CI : installation Python minimale dans le job backend pour exécuter le worker réel pendant le test d'intégration.

## Limites restantes

- Pas d'anonymisation effective dans ce module : seules des occurrences indicatives sont comptées.
- Pas de nettoyage, dédoublonnage ou transformation des données.
- Pas de validation métier de paires question/réponse.
- Pas d'OCR des PDF image.
- Pas de scan antivirus ni de vérification approfondie du type MIME/contenu.
- Pas de transmission à des IA enseignantes ; cette étape viendra après l'approbation d'une politique de données et la mise en place de la passerelle Teacher Gateway.
