# Dataset Redaction & Review — Incrément v0.1

## Objectif

Ajouter une transformation locale ciblée qui remplace deux catégories de données personnelles reconnues par heuristiques :
- adresses e-mail ;
- numéros de téléphone français.

La transformation crée une nouvelle version immuable du dataset, conserve le fichier source et ne modifie jamais les poids d'un modèle. Elle ne contacte aucune IA enseignante.

Le terme utilisé dans le produit est **redaction ciblée**, et non anonymisation.

## Formats supportés

CSV, JSON, JSONL, TXT et Markdown.

Les fichiers PDF sont volontairement exclus de cette première version : une redaction PDF exige une technique qui retire réellement le texte de la couche documentaire, et non un simple ajout visuel ou une extraction/remise en page. Les documents scannés, images, archives et autres formats ne sont pas traités.

## API

### Demander une redaction

`POST /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/redactions`

Le backend :
1. vérifie le projet, le dataset et la version ;
2. refuse les formats non supportés et les sources préparées qui n'ont pas été approuvées ;
3. crée une tâche `DatasetPreparation` persistée en `QUEUED` ;
4. après commit DB, soumet le travail à un exécuteur borné ;
5. exécute le script local `prepare_dataset.py` via un `ProcessBuilder` à arguments explicites, sans shell ;
6. crée une nouvelle version `PREPARED` dans le même dataset avec SHA-256 et lineage vers la source ;
7. place la version en `PENDING` et la tâche en `READY_FOR_REVIEW`.

Réponse : `202 Accepted` avec l'identifiant de préparation.

### Lire la préparation

`GET /api/projects/{projectId}/dataset-preparations/{preparationId}`

### Historique des préparations d'une version

`GET /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/preparations`

### Télécharger une version

`GET /api/projects/{projectId}/datasets/{datasetId}/versions/{versionNumber}/content`

Le backend vérifie l'appartenance au projet, résout la clé de stockage interne et transmet le contenu sans exposer de chemin système.

### Approuver / rejeter

- `POST /api/projects/{projectId}/dataset-preparations/{preparationId}/approve`
- `POST /api/projects/{projectId}/dataset-preparations/{preparationId}/reject`

Le corps facultatif peut contenir un commentaire de revue. Seules les tâches `READY_FOR_REVIEW` peuvent être décidées. La décision met à jour simultanément l'état de la préparation et la revue de la version de sortie.

États de tâche :
- `QUEUED`
- `RUNNING`
- `READY_FOR_REVIEW`
- `APPROVED`
- `REJECTED`
- `FAILED`
- `TIMED_OUT`

États de version :
- source : `kind=SOURCE`, `reviewStatus=NOT_REQUIRED` ;
- candidate : `kind=PREPARED`, `reviewStatus=PENDING` ;
- après revue : `APPROVED` ou `REJECTED`.

## Règles de sécurité et de gouvernance

- L'original reste une version séparée et téléchargeable.
- La version préparée a une nouvelle clé de stockage et une nouvelle empreinte SHA-256.
- La classification du projet et du dataset n'est jamais abaissée par cette opération.
- Une version préparée ne peut pas être une source d'une nouvelle transformation tant qu'elle n'a pas été approuvée.
- Une `ProductionRun` ne peut pas utiliser une version `PREPARED` tant qu'elle n'est pas approuvée.
- Les données `CONFIDENTIAL` et `RESTRICTED` restent soumises à `LOCAL_ONLY`.
- Une tâche n'est soumise au worker qu'après commit DB. Le worker réclame atomiquement les tâches `QUEUED`.
- Le stockage de sortie est supprimé si la transaction de métadonnées échoue.
- L'exécuteur est borné et le processus Python dispose d'un délai maximal configurable.
- Aucun appel réseau, aucune clé API et aucune commande shell ne sont utilisés par ce pipeline.

## Rapport produit

Le résumé contient le format, le nombre d'enregistrements ou de lignes, le nombre d'e-mails/téléphones remplacés, la taille et l'empreinte de sortie, la méthode utilisée et les limitations. Il ne contient pas les valeurs détectées.

## Limites importantes

Cette opération **n'est pas une anonymisation exhaustive** et ne constitue pas une garantie de conformité RGPD. Elle ne détecte pas nécessairement les noms, adresses postales, IBAN, numéros client/contrat, données médicales, informations libres, identifiants indirects ou les variantes non reconnues des formats visés. Les expressions régulières peuvent aussi produire des faux positifs.

Le contrôle humain est obligatoire avant usage d'une version préparée dans une production. Même approuvée, cette version conserve la classification initiale et n'est pas automatiquement autorisée à être envoyée à un service distant.

L'API de revue n'est pas encore associée à une identité utilisateur : l'authentification, les rôles, les signatures d'approbation et l'isolation multi-tenant restent des prérequis avant une exposition commerciale.

## Tests attendus

- redaction CSV, JSON imbriqué, JSONL, TXT et Markdown ;
- source inchangée, version candidate et nouveau SHA-256 ;
- aucun contenu brut dans le rapport ;
- redaction idempotente et gestion des collisions de clés JSON ;
- formats non supportés et fichiers invalides ;
- API asynchrone bout en bout Java → Python ;
- téléchargement original/candidat ;
- blocage d'une ProductionRun avant approbation et acceptation après approbation.
