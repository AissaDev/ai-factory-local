# Contribuer à AI Factory Local

Merci de contribuer à AI Factory Local. Le projet est un prototype local-first en évolution ; les contributions doivent préserver la sécurité des données, la traçabilité et la distinction entre fonctions réelles et démonstrations.

## Préparer l'environnement

Versions de référence :
- Java 17 et Maven 3.9+
- Node.js 20+ et npm
- Python 3.11+
- Docker Desktop ou Docker Engine pour Ollama et Qdrant lorsqu'ils sont nécessaires

Depuis la racine du dépôt :

```bash
python -m pip install -r ai-engine/requirements-core.txt
python -m compileall -q ai-engine
python -m unittest discover -s ai-engine/tests -p "test_*.py" -v
```

Backend :

```bash
cd backend
mvn --batch-mode clean verify
```

Frontend :

```bash
cd frontend
npm ci
npm run build
```

Les tests d'intégration du backend peuvent lancer les scripts Python locaux. Installez donc les dépendances légères avant `mvn verify`.

## Workflow de contribution

1. Ouvrir une issue décrivant le problème ou la proposition, sauf correction triviale.
2. Créer une branche ciblée depuis la branche par défaut : `feature/<sujet>`, `fix/<sujet>` ou `docs/<sujet>`.
3. Limiter la PR à un incrément cohérent et documenter les décisions d'architecture.
4. Ajouter des tests automatisés pour les comportements, transitions d'état et erreurs modifiés.
5. Mettre à jour la documentation, les limites connues et les exemples de configuration.
6. Ouvrir une Pull Request avec le périmètre, les risques et les commandes de test réellement exécutées.

## Exigences de qualité et de sécurité

- Ne jamais ajouter de secret, clé API, mot de passe, certificat privé ou fichier `.env`.
- Ne jamais committer de dataset utilisateur, donnée personnelle réelle, modèle téléchargé, checkpoint, index vectoriel ou artefact d'entraînement.
- Utiliser uniquement des fixtures synthétiques dans les tests.
- Ne pas afficher de contenu source sensible dans les logs, erreurs ou rapports.
- Toutes les opérations longues doivent être pilotées par des jobs persistés, bornés et traçables.
- Le backend reste l'autorité pour les contrôles de projet, de classification, de fournisseur et d'approbation.
- Ne pas exécuter de shell, SQL ou accès filesystem arbitraire généré par un modèle.
- Une métrique doit provenir d'un calcul réel ; une simulation doit être explicitement identifiée.
- Vérifier la licence et les conditions d'utilisation des nouvelles dépendances, modèles et datasets.

## Architecture

Conserver le monolithe modulaire Spring Boot et le moteur Python séparé tant qu'un besoin mesuré ne justifie pas une autre architecture. React communique avec Spring Boot ; le frontend ne lance jamais directement un worker Python ou un fournisseur IA.

Pour les opérations de données, préserver les versions sources, produire des sorties immuables et exiger une revue humaine lorsque le flux le prévoit.

## Communication

Les issues et PR doivent rester factuelles, reproductibles et respectueuses. Ne publiez pas de données confidentielles dans une issue publique. Pour une vulnérabilité, suivre les consignes de SECURITY.md.
