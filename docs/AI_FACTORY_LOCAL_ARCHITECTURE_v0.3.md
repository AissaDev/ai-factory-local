# AI Factory Local — Architecture produit et technique

**Version :** 0.3  
**Statut :** baseline d'architecture à implémenter par incréments  
**Projet :** `AissaDev/ai-factory-local`

## 1. Vision produit

AI Factory Local est une plateforme de production de solutions IA personnalisées. Un client démarre à partir :
- d'un dataset ou corpus documentaire ;
- d'un modèle existant compatible ;
- des deux à la fois.

Il décrit le résultat attendu en langage naturel. La plateforme recommande puis orchestre une ou plusieurs stratégies pour produire un livrable adapté à son besoin, avec une exécution locale par défaut et la possibilité d'utiliser explicitement des IA enseignantes distantes.

La valeur principale n'est pas le dashboard : c'est la capacité à transformer des ressources existantes en une solution IA versionnée, évaluée, pilotable en langage naturel et déployable dans l'environnement du client.

## 2. Les trois types de livrables

| Parcours | Entrées minimales | Opérations | Livrable exact |
|---|---|---|---|
| Fine-tuning | Modèle de base + dataset d'entraînement | Préparation, enrichissement éventuel, LoRA/QLoRA, évaluation | Adaptateur ou modèle ajusté, manifeste et rapport |
| RAG | Modèle d'inférence + corpus documentaire | Extraction, segmentation, embeddings, indexation, retrieval, évaluation | Assistant RAG versionné (modèle + index + configuration), pas un nouveau poids |
| Hybride | Modèle + dataset + corpus | Fine-tuning et pipeline RAG coordonnés | Modèle ajusté et assistant RAG associés |

Un RAG seul ne modifie pas les poids du modèle. L'interface et les rapports doivent employer le bon vocabulaire : « assistant RAG créé » et non « modèle entraîné ».

Le pré-entraînement d'un grand modèle depuis zéro n'est pas dans le MVP : il exige des volumes de données et de calcul disproportionnés pour le premier produit.

## 3. Deux familles d'IA

### 3.1 IA enseignantes / évaluatrices

GPT, Claude, Gemini ou un modèle local peuvent jouer plusieurs rôles :
- analyser le besoin et proposer une stratégie ;
- produire des exemples synthétiques structurés à partir de sources autorisées ;
- annoter, reformuler ou critiquer des exemples ;
- générer des jeux de tests candidats ;
- évaluer les sorties d'un modèle selon une grille explicite ;
- expliquer les erreurs et proposer une prochaine expérience.

Elles n'entraînent pas directement les poids du modèle local via leur API. Elles produisent des démonstrations, des labels, des critiques ou des exemples. Le moteur local effectue ensuite l'entraînement du modèle cible.

### 3.2 Modèle cible / modèle produit

Le modèle de base est sélectionné selon son architecture, sa licence, le format, la mémoire requise, le matériel disponible et les capacités du moteur. Le modèle produit est un artefact local versionné : adaptateur, modèle fusionné si compatible, ou package de déploiement.

Les IA enseignantes et les modèles cibles sont deux ressources distinctes dans le modèle métier, même si un modèle local peut remplir les deux rôles.

## 4. Le copilote conversationnel est une fonctionnalité centrale

Chaque conversation est attachée à un projet et, lorsqu'il existe, à une `ProductionRun`. Elle conserve les messages, les décisions, les plans, les actions proposées, les approbations et les résultats.

L'utilisateur peut orienter l'ensemble du cycle en langage naturel :
- « Ajoute des exemples sur les cas de résiliation. »
- « Le modèle doit répondre en français professionnel et citer les passages utilisés. »
- « Analyse pourquoi il confond les exclusions et les délais de carence. »
- « Compare la version actuelle et la version précédente. »
- « Prépare une nouvelle expérience avec les corrections validées. »

Le copilote traduit une demande en plan structuré et en actions métier typées. Il ne dispose jamais d'un accès libre au shell, au SQL, au système de fichiers ou au réseau.

### Cycle d'une demande

1. Comprendre l'intention et le contexte autorisé.
2. Lire l'état du projet, les versions de données/modèles et les résultats.
3. Proposer un plan et expliquer les effets attendus.
4. Vérifier droits, confidentialité, budget, capacités et risques côté backend.
5. Demander une approbation lorsque la politique l'exige.
6. Exécuter uniquement les outils enregistrés dans une allowlist.
7. Afficher les événements réels, les résultats et les erreurs.
8. Enregistrer le feedback comme instruction ou donnée candidate traçable.

Un message de feedback ne modifie jamais instantanément les poids du modèle. Il peut créer une correction candidate, un exemple validé, une demande de nouvelle expérience, une modification de prompt ou une modification de configuration.

## 5. IA enseignante : politique de données

Le fonctionnement doit être **local-first**, pas « offline garanti » dans tous les cas.

Modes de politique :
- `LOCAL_ONLY` : aucun contenu du projet n'est transmis à un fournisseur distant ;
- `APPROVED_REMOTE` : seuls les fournisseurs configurés et les catégories de données explicitement autorisées peuvent être utilisés ;
- `REMOTE_METADATA_ONLY` : le fournisseur distant ne reçoit que des métadonnées non sensibles ou des extraits explicitement autorisés.

La politique est évaluée côté backend avant tout appel. Le frontend ne transporte jamais les clés API. Les secrets ne sont ni stockés dans Git, ni renvoyés au navigateur, ni écrits dans les logs.

La classification d'un dataset ne peut pas être déduite avec certitude d'un simple choix utilisateur. Les flux distants doivent afficher les données qui seraient transmises et appliquer des contrôles adaptés. L'anonymisation automatique réduit certains risques mais ne constitue pas, à elle seule, une garantie de conformité RGPD.

## 6. Architecture technique

### Plan de contrôle — Spring Boot / Java

Responsabilités :
- projets, politiques, configurations et métadonnées ;
- `ProductionRun`, plans agentiques, approbations et jobs persistés ;
- registre des outils et contrôle des permissions ;
- passerelle vers les IA enseignantes ;
- appels au moteur Python ;
- historique, audit, événements et versions d'artefacts.

### Plan IA — Python

Responsabilités :
- profilage et validation des datasets ;
- génération/validation technique de données candidates ;
- fine-tuning LoRA/QLoRA ;
- RAG : ingestion, embeddings, retrieval ;
- évaluations et benchmarks ;
- manifeste, packaging et export des artefacts.

### Plan des fournisseurs et runtimes

- IA enseignantes : adaptateurs indépendants pour API distantes et modèles locaux ;
- modèles cibles : registre des modèles, licences et compatibilité ;
- inférence locale : Ollama, llama.cpp ou vLLM selon les modèles et contraintes ;
- stockage : PostgreSQL pour les métadonnées, Qdrant pour les vecteurs, fichiers locaux pour datasets et artefacts.

React ne parle pas directement à un fournisseur IA ou au worker Python. Toutes les opérations passent par Spring Boot.

## 7. Concepts métier canoniques

- `AIProject` : espace de travail du client et ses politiques.
- `ProductionRun` : demande de production de solution IA, racine du parcours.
- `Dataset` / `DatasetVersion` : dataset logique et snapshots immuables.
- `BaseModelReference` : modèle de départ, licence et compatibilité.
- `TeacherProviderConfig` : fournisseur, modèle, capacité et référence sécurisée au secret.
- `TeacherTask` : génération, critique ou évaluation effectuée par une IA enseignante.
- `EnrichmentProposal` : lot d'exemples synthétiques à examiner.
- `AgentSession` / `AgentMessage` : conversation et historique.
- `AgentPlan` / `AgentAction` : plan proposé et actions typées.
- `ApprovalRequest` : approbation requise avant une action sensible.
- `TrainingExperiment` : configuration reproductible d'entraînement.
- `Job` / `JobEvent` / `TrainingMetric` : exécution et événements réels.
- `ModelArtifact` : modèle ou adaptateur produit.
- `KnowledgeBase` / `KnowledgeBaseVersion` : corpus RAG et versions d'index.
- `EvaluationSuite` / `EvaluationRun` : tests et résultats comparatifs.
- `Deployment` : service d'inférence publié.
- `AuditEvent` : trace des décisions, approbations et actions.

Les entités sont liées à un projet. Les versions utilisées par une exécution sont immuables.

## 8. Stratégie automatique

La stratégie `AUTO` doit être une recommandation justifiée, pas une décision opaque.

| Besoin | Stratégie recommandée |
|---|---|
| Répondre à partir de documents qui changent souvent | RAG |
| Apprendre un format, un style ou un comportement stable | Fine-tuning après mesure du besoin |
| Apprendre un comportement et répondre à partir de connaissances évolutives | Hybride |
| Objectif, données ou modèle insuffisamment définis | Demander des précisions / préparer un diagnostic |

Le système doit mesurer les résultats d'une baseline avant de proposer un fine-tuning. Il doit signaler quand un prompt ou un RAG suffit, plutôt que d'entraîner inutilement.

## 9. Évaluation et publication

Ne pas confondre :
- métriques d'entraînement : loss, learning rate, epochs, steps/sec ;
- métriques de tâche : précision, rappel, F1, exact match ou métrique adaptée ;
- évaluation par juge IA : rubric, modèle juge, version de prompt et limites ;
- évaluation humaine : réponses revues et décisions enregistrées.

Le modèle de base et le modèle adapté doivent être comparés sur le même jeu de test versionné, séparé du dataset d'entraînement et non transmis à l'IA enseignante pendant la génération. Une version n'est publiable que si elle satisfait les seuils définis par le projet et les contrôles requis.

## 10. Sécurité d'exécution de l'agent

Le LLM peut proposer des outils mais le backend est l'autorité :
- authentification, autorisation et appartenance au projet ;
- validation stricte des schémas d'entrée ;
- allowlist d'actions ;
- budgets et limites CPU/RAM/GPU/disque/durée ;
- confirmation pour les opérations coûteuses, distantes ou irréversibles ;
- idempotence des commandes ;
- logs structurés sans secrets ni données personnelles inutiles ;
- isolation du worker et des répertoires par job ;
- interdiction d'exécuter des commandes shell ou du SQL générés par le LLM.

## 11. États métier

`ProductionRun` :
`DRAFT → ANALYZING → PLAN_READY → WAITING_APPROVAL → PREPARING_DATA → ENRICHING_DATA → TRAINING / BUILDING_RAG → EVALUATING → READY_FOR_REVIEW → PUBLISHED`

États alternatifs : `BLOCKED`, `FAILED`, `CANCELLED`, `REJECTED`.

Un `Job` suit :
`CREATED → QUEUED → VALIDATING → RUNNING → SUCCEEDED`, avec fins alternatives `FAILED` et `CANCELLED`.

Les transitions sont contrôlées, persistées, horodatées et idempotentes. Les jobs longs ne doivent pas bloquer les requêtes HTTP.

## 12. Contrat Spring Boot ↔ Python

Le backend soumet un job par identifiant stable avec :
- `jobId`, `projectId`, `jobType` ;
- références immuables des entrées ;
- paramètres validés ;
- limites de ressources ;
- version du contrat et mode d'événement.

Le moteur renvoie des événements versionnés : job accepté, phase changée, progression, métrique rapportée, log, artefact créé, succès ou échec. Les métriques ne sont envoyées que si elles ont été réellement calculées. L'état final vérifie aussi le code de sortie et le manifeste de l'artefact.

Le premier incrément utilise une API HTTP interne ou un processus local encapsulé. Kafka et Kubernetes ne sont pas requis au départ.

## 13. Plan d'implémentation

1. **Socle de confiance** : audit, CI exécutable, configuration, contrats, tests.
2. **ProductionRun et Job** : persistance, transitions, événements, API et UI réelle.
3. **Dataset Studio** : import sécurisé, versionnement, profilage, validation et propositions candidates.
4. **Teacher Gateway** : un premier fournisseur réel, secrets serveur, format structuré, quotas et politique locale/distante.
5. **Fine-tuning réel** : préflight matériel, modèle compatible, LoRA, logs, checkpoints et artefact.
6. **Évaluation comparative** : baseline, jeux de test gelés, métriques métier et revue humaine.
7. **Copilote exécutable** : conversation contextualisée, outils allowlistés, plan et approbations.
8. **RAG et hybride** : ingestion, citations, tests de retrieval et assemblage des livrables.
9. **Déploiement et gouvernance** : endpoints, versionnement, audit et rollback.

## 14. Definition of Done

Une fonctionnalité est terminée lorsque :
- le parcours nominal et ses erreurs sont documentés ;
- les états et effets sont persistés ;
- les permissions et politiques sont appliquées côté serveur ;
- les données et métriques affichées sont réelles ou explicitement signalées comme démonstration ;
- les tests unitaires et d'intégration pertinents passent ;
- la CI exécute réellement les tests et builds ;
- les secrets et données privées ne sont pas exposés ;
- les instructions Windows/WSL2, Linux et Docker applicables sont documentées ;
- une auto-revue vérifie les régressions et les limites restantes.

## 15. Hors périmètre du premier incrément

- entraînement d'un foundation model depuis zéro ;
- mise à jour des poids en temps réel à chaque message utilisateur ;
- agent disposant d'un shell ou d'un accès filesystem libre ;
- publication automatique sans évaluation ;
- Kafka, Kubernetes et microservices distribués prématurés ;
- promesse d'un fonctionnement GPU identique sur toutes les machines Windows.

---

**Règle produit non négociable :** AI Factory Local ne doit jamais annoncer qu'un modèle a été entraîné, qu'un RAG est indexé ou qu'un modèle est évalué si le moteur ne l'a pas réellement fait.
