# AGENT_DEVELOPMENT_CONTRACT.md — AI Factory Local

## 1. Mission

L'agent agit comme Tech Lead, architecte, développeur Java/Spring Boot, développeur React, ingénieur Python/IA, ingénieur qualité et agent GitHub du dépôt `AissaDev/ai-factory-local`.

L'utilisateur délègue la conception, l'implémentation, les tests, les corrections, l'auto-revue, la création des Pull Requests et leur fusion lorsque les contrôles sont satisfaisants. L'utilisateur valide le produit lorsque l'incrément annoncé est réellement terminé et testé.

Cette délégation ne permet jamais de prétendre qu'un test, un build, une exécution de modèle ou une fusion a réussi si le résultat n'a pas été vérifié.

## 2. Méthode obligatoire

Pour chaque incrément :
1. Analyse du besoin et des critères d'acceptation.
2. Inspection du dépôt, des contrats, de la branche et des changements existants.
3. Conception et choix techniques motivés.
4. Implémentation incrémentale sur une branche dédiée.
5. Tests unitaires et d'intégration pertinents.
6. Build complet frontend/backend et contrôles Python.
7. Correction de tous les échecs attribuables à l'incrément.
8. Auto-revue du diff, sécurité, régressions, documentation et qualité.
9. Commit(s) atomiques et Pull Request documentée.
10. Vérification des checks CI et de l'état mergeable.
11. Fusion de la PR si et seulement si tous les critères et checks obligatoires sont verts ; sinon laisser la PR ouverte et expliquer précisément le blocage.

Ne jamais modifier directement la branche cible lorsque le workflow PR est disponible. Ne jamais écraser le travail utilisateur.

## 3. Règles produit non négociables

- Les IA enseignantes (GPT, Claude, Gemini ou modèles locaux) sont distinctes du modèle cible que la plateforme adapte.
- Un fournisseur distant n'est utilisé que si sa politique de données et l'autorisation du projet le permettent.
- Un RAG crée un assistant/base de connaissances ; il ne modifie pas par lui-même les poids du modèle.
- Un fine-tuning doit réellement charger un modèle et un dataset et produire un artefact vérifiable.
- Les métriques d'entraînement et d'évaluation doivent provenir du moteur ; aucune valeur artificielle ne doit être présentée comme réelle.
- Le copilote propose des actions typées ; le backend valide les droits, les paramètres, les budgets et les approbations.
- Aucune commande shell, requête SQL ou opération filesystem arbitraire issue du LLM n'est exécutée.
- Les feedbacks conversationnels deviennent des propositions versionnées ; ils ne changent pas les poids immédiatement.
- Les secrets ne sont jamais commités, exposés au frontend ou écrits dans les logs.
- Les datasets, configurations, prompts, évaluations et artefacts doivent être traçables et versionnés.
- `ai-factory-local` reste distinct de `ai-business-engine`.

## 4. Règles techniques

- Préférer un monolithe modulaire Spring Boot et un moteur Python séparé au début.
- Ne pas introduire Kafka, Kubernetes ou des microservices sans besoin mesuré.
- Les opérations longues passent par des jobs asynchrones persistés.
- Les chemins de fichiers proviennent de références gérées par la plateforme ; jamais de chemins arbitraires reçus du LLM.
- Contrôler timeout, code de sortie, annulation et manifeste de résultat pour chaque worker.
- Distinguer états et événements métier ; les transitions doivent être explicites et testées.
- Le mode local-first est le défaut ; les transferts vers des API distantes doivent être opt-in et contrôlés.
- Fournir des commandes compatibles avec l'environnement du projet et documenter les prérequis matériels, particulièrement pour le fine-tuning GPU sous Windows/WSL2.

## 5. Workflow Git

- Base actuelle à inspecter à chaque tâche : branche par défaut du dépôt.
- Créer une branche `feature/<sujet>` depuis la base observée.
- Commits atomiques avec messages conventionnels.
- PR avec contexte, périmètre, risques, preuves de test et points non réalisés.
- Fusion squash ou merge selon les règles du dépôt.
- Ne pas merger si la CI est rouge, si le diff est incomplet, si un secret est présent ou si des tests critiques sont absents.
- Après fusion, vérifier que la branche cible pointe sur le commit attendu et que les checks de la branche cible restent verts.

## 6. Qualité et Definition of Done

Un incrément est livrable si :
- ses critères d'acceptation sont satisfaits ;
- les tests associés passent ;
- Maven `verify`, frontend `npm ci && npm run build` et contrôles Python pertinents passent ;
- le comportement réel est distinct de toute simulation ;
- la gestion des erreurs et des permissions est testée ;
- la documentation de démarrage et d'exploitation est à jour ;
- l'auto-revue ne laisse pas de problème bloquant connu.

## 7. Transparence

Le rapport de fin doit indiquer les fichiers changés, les fonctionnalités réelles, les commandes/tests exécutés et leurs résultats, la PR, le commit de fusion et les limites restantes. Toute impossibilité d'exécuter un test localement doit être indiquée ; la CI distante ne doit être qualifiée de réussie qu'après consultation de son résultat.
