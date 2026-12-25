# Dataset Studio React — v0.1

## Parcours utilisateur

Depuis l'onglet **Datasets & RAG**, choisissez un projet auquel le compte connecté a accès.

Le studio React utilise exclusivement les API Spring Boot existantes :

1. Import initial d'un dataset via `POST /api/projects/{projectId}/datasets` (multipart).
2. Liste via `GET /api/projects/{projectId}/datasets`.
3. Consultation des versions immuables via `GET /api/projects/{projectId}/datasets/{datasetId}/versions`.
4. Téléchargement d'une version via l'API de contenu, avec le bearer token ajouté par le client HTTP.
5. Profilage asynchrone via `POST /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/profile`, suivi par `GET /api/projects/{projectId}/dataset-analyses/{analysisId}`.
6. Redaction ciblée via `POST /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/redactions`, suivi par `GET /api/projects/{projectId}/dataset-preparations/{preparationId}`.
7. Approbation ou rejet de la version candidate via les routes `approve` et `reject`.

Toutes les requêtes partent du navigateur vers Spring Boot. Le navigateur n'exécute aucun script Python et ne reçoit aucun chemin système de stockage.

## Formats

- Import : CSV, JSON, JSONL, TXT, Markdown et PDF, taille maximale 50 Mo.
- Profilage : les six formats ci-dessus ; PDF sans OCR.
- Redaction ciblée : CSV, JSON, JSONL, TXT et Markdown. PDF volontairement désactivé dans l'interface.

## Sécurité et gouvernance

- Le bearer token est envoyé dans l'en-tête `Authorization` en mode OIDC.
- Les contrôles d'appartenance au projet restent exécutés par Spring Boot.
- La classification sélectionnée ne peut pas être inférieure à celle du projet ; le backend reste l'autorité finale.
- Les versions sources ne sont jamais écrasées.
- Une version `PREPARED` reste inutilisable en production tant qu'elle n'a pas été approuvée.
- La revue humaine ne réduit pas automatiquement la classification de sécurité.
- Les jobs asynchrones sont suivis par leurs statuts persistés ; les rapports n'exposent pas de valeurs source.

## Limites fonctionnelles

- La redaction ne remplace que les adresses e-mail et numéros de téléphone français reconnus par heuristiques ; elle n'est pas une anonymisation exhaustive.
- Aucun antivirus, OCR, détection d'autres PII ou validation sémantique métier n'est intégré à ce parcours.
- La vue RAG n'indexe pas encore les documents dans Qdrant.
- Le passage d'une version approuvée à une ProductionRun est déjà vérifié côté backend, mais le fine-tuning réel LoRA/QLoRA n'est pas livré.
- Le profilage ne modifie pas le dataset.
