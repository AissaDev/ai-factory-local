# Audit initial du dépôt — AI Factory Local

**Date :** 2026-12-25  
**Branche auditée :** `feature/ai-factory-local-v1`  
**Commit observé :** `059f7c7de9a4a39e78e5e59585465ed381e6b4fd`  
**Périmètre :** structure GitHub, backend Spring Boot, frontend React/Vite, moteur Python, Docker Compose et CI.

## 1. État constaté

Le dépôt est un monorepo encore très initial :
- `backend/` : application Spring Boot 3.2.4 / Java 17, JPA/H2, endpoint de jobs ;
- `frontend/` : React 18, Vite, Tailwind, Lucide et Recharts ;
- `ai-engine/` : deux scripts Python, anonymisation PII et script d'entraînement ;
- `docker-compose.yml` : Ollama et Qdrant ;
- `.github/workflows/ci.yml` : build Maven et build frontend.

Le dépôt accessible ne contient pas encore de contrat `AGENTS.md` ou `AGENT_DEVELOPMENT_CONTRACT.md`, ni de répertoire de tests backend ou Python dans l'arborescence inspectée.

## 2. Constats à traiter

### Backend

1. `TrainingExecutionService` stocke les jobs dans un `ConcurrentHashMap`. Les données disparaissent au redémarrage ; l'entité JPA `ModelJob` n'est pas reliée à un repository.
2. Le service crée un job d'exemple au démarrage : ce job ne correspond pas à une exécution utilisateur et pollue les métriques du tableau de bord.
3. La méthode annotée `@Async` est appelée depuis la même instance de service. L'appel interne contourne le proxy Spring ; en outre, l'activation asynchrone n'est pas configurée. L'appel ne doit donc pas être considéré comme asynchrone.
4. Le code de sortie du processus Python n'est pas contrôlé.
5. Le lancement dépend du chemin courant et du nom de commande `python`. Le modèle et le dataset sont passés comme paramètres mais ne sont pas validés par un registre de ressources.
6. Le statut, les logs, les métriques et les artefacts ne sont pas persistés.

### Moteur Python

1. `train_local.py` est un simulateur : il utilise `time.sleep` et calcule artificiellement loss et accuracy à partir du numéro d'epoch.
2. Le script ne lit pas le dataset et ne charge pas le modèle.
3. Aucun adaptateur LoRA/QLoRA n'est produit et aucun manifeste d'artefact n'est écrit.
4. Les dépendances de `requirements.txt` ne sont pas exploitées par le script actuel.

### Frontend

1. Les cartes « Modèles actifs », volume dataset et état des services affichent des valeurs codées en dur.
2. Le graphe utilise des métriques de démonstration quand il n'existe aucun job.
3. Le statut Ollama/Qdrant affiché est fixe et ne provient pas de health checks.
4. Le chatbot ajoute le message utilisateur puis lance systématiquement un job prédéfini avec un nom aléatoire : il n'interprète pas réellement la demande.
5. L'anonymisation est simulée par `setTimeout` et des remplacements codés en dur dans le navigateur ; elle n'appelle pas le script Python.
6. L'onglet RAG présente des collections fictives codées en dur.

### Persistance et infrastructure

- H2 est configuré en mémoire ; la persistance du domaine n'est donc pas établie.
- Compose ne déclare ni volumes persistants explicites pour Ollama/Qdrant, ni health checks.
- Aucun stockage d'artefacts, workspace par job ou politique de ressources n'est encore défini.

### CI

- Maven est lancé avec `-DskipTests` : aucun test backend ne peut bloquer le pipeline.
- Le frontend utilise `npm install` plutôt que `npm ci`.
- Aucun contrôle Python ni test Python n'est exécuté.
- Le déclencheur pull request cible uniquement `main`, alors que la seule branche trouvée au moment de l'audit est `feature/ai-factory-local-v1`.

## 3. Risques prioritaires

| Priorité | Risque | Mesure |
|---|---|---|
| P0 | Présenter des métriques simulées comme un véritable entraînement | Marquer les fonctions démonstratives et les retirer progressivement des parcours réels |
| P0 | Toute demande du chatbot démarre un entraînement | Remplacer par compréhension, plan, contrôle de politique et approbation |
| P0 | Jobs non persistés | Ajouter ProductionRun/Job et un repository |
| P1 | Exécution locale non fiable | Encapsuler le worker, valider les entrées, contrôler le code de sortie et les timeouts |
| P1 | CI non bloquante sur les tests | Maven verify, Python unittest, npm ci/build |
| P1 | Promesse « 100% offline » incompatible avec des enseignants distants optionnels | Employer « local-first » et expliciter toute sortie de données |
| P2 | Architecture monolithique sans domaines nommés | Organiser les modules métier dans le monolithe avant d'envisager des microservices |

## 4. Ordre de correction proposé

1. Ajouter le contrat d'ingénierie du dépôt et rendre la CI vérifiable.
2. Créer `ProductionRun`, `Job`, les statuts contrôlés et la persistance.
3. Séparer le service d'exécution du cycle HTTP ; retirer les jobs d'exemple et les métriques artificielles du parcours réel.
4. Créer les références de datasets et de modèles avant d'autoriser les traitements.
5. Ajouter le Teacher Gateway avec secrets côté serveur et politique de données.
6. Construire un vrai fine-tuning sur une configuration/machine compatibles.
7. Ajouter le copilote exécutable uniquement après le registre d'outils et les validations serveur.
8. Construire ensuite les parcours RAG et hybride.

## 5. Limites de cet audit

Cet audit est fondé sur les fichiers et répertoires retournés par l'API GitHub pour la branche et le commit indiqués. Aucun build local Windows/Linux, aucune exécution GPU et aucun test d'inférence réelle n'ont été effectués à cette étape. Les dépendances et la compatibilité matérielle restent à vérifier pendant les incréments d'implémentation.
