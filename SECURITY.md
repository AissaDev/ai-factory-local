# Politique de sécurité

## Statut du projet

AI Factory Local est encore un prototype expérimental. À la date de cette politique, l'authentification, les rôles/permissions et l'isolation multi-tenant ne sont pas encore complets. Les endpoints de préparation et de revue ne doivent donc pas être considérés comme une frontière de sécurité adaptée à une exposition Internet ou à des utilisateurs non fiables.

Jusqu'à la livraison et à la vérification de ces contrôles :
- exécuter le projet dans un environnement local ou réseau de développement de confiance ;
- ne pas exposer directement les ports du backend, H2, Ollama ou Qdrant à Internet ;
- n'utiliser que des datasets synthétiques ou explicitement autorisés ;
- ne pas stocker de secrets dans le dépôt, les logs ou le frontend.

## Signaler une vulnérabilité

Ne publiez pas de détails exploitables dans une issue publique.

Utilisez la fonctionnalité de signalement privé de vulnérabilité de GitHub si elle est activée pour ce dépôt. Si elle n'est pas disponible, contactez le mainteneur via son profil GitHub : https://github.com/AissaDev

Merci de fournir :
- une description concise de l'impact ;
- les versions, commit SHA et composants concernés ;
- les étapes de reproduction avec des données synthétiques ;
- toute mesure d'atténuation connue.

N'incluez aucun dataset client, secret, jeton, clé privée ou donnée personnelle dans votre rapport.

## Périmètre

Les signalements concernant la confidentialité des données, l'exécution des workers, les contrôles d'accès, les dépendances et la chaîne CI sont pertinents. Les tests doivent être effectués uniquement sur des environnements et ressources pour lesquels vous disposez d'une autorisation.
