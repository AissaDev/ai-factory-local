# Production Run Domain — Incrément v0.1

## Objectif

Cet incrément établit la racine métier d'un parcours de production IA. Un `ProductionRun` représente une demande de client, pas encore un entraînement démarré. Il conserve le besoin, la stratégie souhaitée, les références aux ressources de départ et la politique de données à appliquer.

Aucun modèle n'est chargé, aucun dataset n'est modifié et aucun job Python n'est lancé à la création de cette ressource.

## API

### Créer un projet

`POST /api/projects`

Exemple :

```json
{
  "name": "Assistant prévoyance",
  "description": "Projet de spécialisation métier",
  "defaultTeacherDataPolicy": "LOCAL_ONLY",
  "defaultDataClassification": "INTERNAL"
}
```

Les valeurs par défaut côté serveur sont :
- `defaultTeacherDataPolicy = LOCAL_ONLY`
- `defaultDataClassification = INTERNAL`

Réponses :
- `201 Created` avec l'identifiant et les métadonnées du projet ;
- `400 Bad Request` si le nom ou la politique est invalide.

### Lister et lire les projets

- `GET /api/projects`
- `GET /api/projects/{projectId}`

### Créer une production

`POST /api/projects/{projectId}/production-runs`

Exemple :

```json
{
  "name": "Assistant prévoyance v1",
  "objective": "Adapter le modèle aux questions métier validées",
  "requestedStrategy": "FINE_TUNING",
  "datasetVersionId": "00000000-0000-0000-0000-000000000001",
  "baseModelReference": "hf://org/base-model",
  "teacherDataPolicy": "LOCAL_ONLY",
  "dataClassification": "INTERNAL"
}
```

Champs :
- `name` et `objective` : obligatoires ;
- `requestedStrategy` : `AUTO`, `FINE_TUNING`, `RAG` ou `HYBRID`, défaut `AUTO` ;
- `datasetVersionId` : UUID de la version de dataset (référence déclarative dans cet incrément ; registre dataset à livrer ensuite) ;
- `baseModelReference` : identifiant/URI déclaratif du modèle de base (registre modèles à livrer ensuite) ;
- `teacherDataPolicy` : défaut hérité du projet ;
- `dataClassification` : défaut hérité du projet.

Règles :
1. Au moins une entrée est obligatoire : dataset ou modèle.
2. En `AUTO`, une seule entrée suffit : le diagnostic stratégique pourra demander ou recommander l'autre ressource.
3. `FINE_TUNING`, `RAG` et `HYBRID` exigent dataset et modèle.
4. Les données `CONFIDENTIAL` et `RESTRICTED` ne peuvent utiliser que `LOCAL_ONLY`.
5. Le statut est exclusivement défini par le serveur à `DRAFT` ; le client ne peut pas imposer un état d'exécution.

### Lire les productions

- `GET /api/projects/{projectId}/production-runs`
- `GET /api/projects/{projectId}/production-runs/{runId}`

Les réponses exposent notamment l'identifiant, la stratégie, le statut, les références de ressources, les politiques et la version de l'entité.

## Modèle de données

### AIProject

- UUID id
- name / description
- defaultTeacherDataPolicy
- defaultDataClassification
- createdAt / updatedAt
- version JPA optimiste

### ProductionRun

- UUID id
- relation obligatoire avec AIProject
- name / objective
- requestedStrategy
- status (initialement DRAFT)
- datasetVersionId nullable
- baseModelReference nullable
- teacherDataPolicy
- dataClassification
- createdAt / updatedAt
- version JPA optimiste

Les tables sont persistées dans H2 fichier par défaut en développement local. La variable `AIFACTORY_DB_URL` permet de configurer une autre URL JDBC. Les tests utilisent une base H2 mémoire isolée et détruite après les tests.

## Ce que cet incrément ne fait pas encore

- Le registre qui vérifie que les UUID de dataset existent réellement.
- Le registre qui vérifie qu'un modèle est téléchargé, compatible, licencié et exécutable.
- L'analyse de stratégie AUTO.
- L'appel à GPT, Claude, Gemini ou un modèle enseignant local.
- L'enrichissement des données.
- La création ou l'exécution de jobs.
- Le fine-tuning, l'indexation RAG, l'évaluation et le déploiement.
- L'authentification, les rôles et l'isolation multi-tenant, qui doivent précéder l'exposition à des clients.
- Les migrations SQL versionnées ; Hibernate `ddl-auto=update` est conservé provisoirement pour le prototype.

## Tests d'intégration

`ProductionRunApiIntegrationTest` couvre :
- création et lecture d'un projet avec valeurs par défaut ;
- création et lecture d'une production de fine-tuning ;
- stratégie AUTO avec dataset seul ;
- rejet d'une stratégie explicite sans toutes les entrées requises ;
- rejet d'une production sans ressource ;
- rejet d'une politique distante sur données confidentielles ;
- réponse 404 pour un projet absent.

Les données de tests sont isolées dans une base H2 en mémoire.
