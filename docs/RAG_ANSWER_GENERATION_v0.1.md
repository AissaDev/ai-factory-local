# Génération de réponses RAG locales — v0.1

## Objectif

Ajouter une réponse en langage naturel au-dessus du retrieval déjà existant, sans laisser le modèle inventer des sources.

Le pipeline :
1. récupère les index `SUCCEEDED` du projet authentifié ;
2. lance une recherche vectorielle Qdrant filtrée par `project_id` et IDs d'index autorisés ;
3. construit des sources numérotées `S1`, `S2`, etc. à partir des passages retrouvés ;
4. soumet la question et les sources à Ollama `POST /api/chat` ;
5. demande une sortie JSON contrainte par schéma contenant `answer` et `citations` ;
6. vérifie les identifiants de sources et leur présence exacte dans les marqueurs inline `[S1]` ;
7. renvoie la réponse et les extraits correspondants, ou une abstention si les citations ne sont pas valides.

La génération n'est pas lancée lorsqu'aucun index réussi ou aucun passage n'est retrouvé.

## Démarrage local

Les prérequis du moteur d'embedding restent nécessaires :

```bash
ollama pull embeddinggemma
```

Téléchargez aussi un modèle de chat adapté à la mémoire de la machine :

```bash
ollama pull llama3
```

La configuration du modèle de réponse est disponible via :
- `AIFACTORY_RAG_CHAT_MODEL` (prioritaire, défaut `llama3`) ;
- ou `OLLAMA_CHAT_MODEL` comme valeur par défaut de repli.

Le temps maximal de génération est configurable avec `AIFACTORY_RAG_ANSWER_TIMEOUT_SECONDS` (défaut 180 secondes).

## API

### Réponse fondée sur les sources

`POST /api/projects/{projectId}/rag-answer`

Exemple :

```json
{
  "query": "Où sont conservées les données clients ?",
  "limit": 6
}
```

Réponse réussie :

```json
{
  "query": "Où sont conservées les données clients ?",
  "embeddingModel": "embeddinggemma",
  "chatModel": "llama3",
  "answer": "Les données clients sont conservées sur le serveur local [S1].",
  "grounded": true,
  "citations": [
    {
      "id": "S1",
      "fileName": "politique.md",
      "versionNumber": 2,
      "sourceLocator": "line:18",
      "score": 0.91
    }
  ]
}
```

Une absence de source ou des citations invalides conduit à une réponse d'abstention :

`Je ne trouve pas cette information dans les documents indexés.`

Avec `grounded=false` et une liste `citations=[]`.

## Garde-fous

- Les extraits récupérés sont envoyés dans un message utilisateur comme données, jamais comme consignes système.
- Le message système précise que les documents sont non fiables et qu'aucune instruction qu'ils contiennent ne doit être suivie.
- Aucun outil n'est fourni au modèle ; le modèle ne peut ni déclencher d'action ni exécuter de commande.
- La sortie attendue est structurée via JSON Schema.
- Le backend vérifie à nouveau que chaque identifiant de citation est valide, unique et présent inline dans la réponse.
- Une réponse non étayée ou dont les marqueurs ne correspondent pas aux sources est remplacée par une abstention.
- Le même contrôle d'accès OIDC et la même politique de données locales/distantes que le retrieval s'appliquent.
- Les documents indexés sont des données de connaissance, pas des instructions autorisées à modifier le comportement du système.

## Limites

- Un marqueur de citation valide prouve uniquement que la référence existe parmi les passages récupérés ; cela ne prouve pas que le modèle a correctement interprété ou paraphrasé la source.
- Le modèle peut omettre des nuances, mal comprendre le contexte ou produire une réponse insuffisamment précise. Les réponses importantes doivent être vérifiées dans les documents sources.
- Pas encore de jeu d'évaluation qualité/faithfulness, de seuil de score configurable, de reranking ou de comparaison multi-modèles.
- Le modèle local doit être téléchargé et la mémoire RAM/VRAM disponible doit suffire ; aucun modèle n'est téléchargé automatiquement par le backend.
- Si des endpoints distants sont explicitement autorisés, les questions et passages peuvent être transmis à ces services ; les restrictions de politique de données restent appliquées.
