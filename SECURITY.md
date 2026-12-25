# Politique de sécurité

## Statut du projet

AI Factory Local reste un prototype expérimental. Le backend fournit maintenant un profil Spring Security OIDC/JWT et une isolation des projets par propriétaire. Le profil de développement `local` est sans authentification et ne doit écouter que sur `127.0.0.1`.

Avant tout usage avec des données sensibles ou des utilisateurs non fiables :
- activer explicitement le profil `oidc` ;
- configurer l'issuer et l'audience de l'API ;
- vérifier le raccordement des clients et l'isolation de chaque nouveau endpoint ;
- déployer derrière TLS et un pare-feu adapté ;
- conserver H2, Ollama, Qdrant et les répertoires de datasets hors de tout accès public.

Le frontend React dispose désormais d'un flux Authorization Code + PKCE configurable avec `oidc-client-ts`. Il doit être configuré avec un client SPA public et une audience API valide ; aucune clé secrète ne doit être placée dans les variables `VITE_*`. La qualification réelle du fournisseur d'identité, de ses audiences et du renouvellement de session reste à effectuer dans chaque déploiement.

Les anciens projets dont le propriétaire n'est pas renseigné restent inaccessibles via l'API OIDC jusqu'à une opération de rattachement contrôlée. Les fonctions de collaboration, invitations et rôles métier avancés ne sont pas encore livrées. Une configuration frontend OIDC partielle échoue désormais de manière fermée au lieu de basculer en mode local.

Consultez [docs/SECURITY_OIDC.md](docs/SECURITY_OIDC.md) pour les variables de configuration et les limites détaillées.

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
