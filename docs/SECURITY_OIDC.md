# Sécuriser le backend avec OIDC

## Modes d'exécution

AI Factory Local expose deux profils Spring explicites :

- `local` (profil par défaut) : profil de développement sans authentification. Le serveur écoute uniquement sur `127.0.0.1` par défaut. Ne modifiez pas cette adresse pour exposer le profil local à un réseau.
- `oidc` : toutes les routes HTTP exigent un access token JWT émis par l'issuer configuré. Les projets sont liés au claim `sub` du jeton et chaque route sous `/api/projects/{projectId}/...` vérifie le propriétaire côté serveur.

Le profil `local` n'est pas un mode de déploiement. Pour tout accès depuis un autre poste, utilisez le profil `oidc`.

## Configuration OIDC

Exemple Linux/macOS :

```bash
export SPRING_PROFILES_ACTIVE=oidc
export AIFACTORY_OIDC_ISSUER_URI=https://<your-identity-domain>
export AIFACTORY_OIDC_AUDIENCE=<api-audience>
export AIFACTORY_BIND_ADDRESS=127.0.0.1
export AIFACTORY_CORS_ALLOWED_ORIGINS=https://<your-frontend-origin>
cd backend
mvn spring-boot:run
```

Sous PowerShell :

```powershell
$env:SPRING_PROFILES_ACTIVE = "oidc"
$env:AIFACTORY_OIDC_ISSUER_URI = "https://<your-identity-domain>"
$env:AIFACTORY_OIDC_AUDIENCE = "<api-audience>"
$env:AIFACTORY_BIND_ADDRESS = "127.0.0.1"
$env:AIFACTORY_CORS_ALLOWED_ORIGINS = "https://<your-frontend-origin>"
cd backend
mvn spring-boot:run
```

Configurez le client OIDC pour demander un access token destiné à l'audience de l'API AI Factory. Le backend valide :
- la signature via les clés publiées par l'issuer OIDC ;
- l'issuer exact ;
- les claims temporels standards ;
- la présence de l'audience configurée dans `AIFACTORY_OIDC_AUDIENCE`.

Les tokens doivent porter un `sub` stable. Le backend utilise ce sujet comme identifiant du propriétaire de projet. Ne faites jamais confiance à un identifiant de propriétaire fourni par le navigateur.

## Isolation des projets

Lorsqu'un projet est créé en profil `oidc`, son `owner_subject` est enregistré depuis le principal authentifié. La liste et la lecture des projets sont filtrées par ce sujet. Un accès à un projet d'un autre sujet retourne volontairement `404` pour ne pas révéler son existence.

Les enregistrements créés avant l'activation d'OIDC ont un propriétaire inconnu (`owner_subject = NULL`) et ne sont donc pas accessibles via le profil OIDC. Il faut une procédure de rattachement contrôlée et auditée avant de réutiliser ces projets ; ne faites pas de mise à jour massive arbitraire du propriétaire.

## CORS et réseau

- `AIFACTORY_CORS_ALLOWED_ORIGINS` est une liste séparée par des virgules d'origines frontend explicites.
- Les credentials navigateur ne sont pas activés ; le client doit envoyer le bearer token dans l'en-tête `Authorization`.
- `AIFACTORY_BIND_ADDRESS` reste lié à loopback par défaut. Pour un déploiement local réseau, choisissez une interface privée adaptée et protégez-la par pare-feu/TLS/reverse proxy.
- La console H2 est désactivée par défaut.
- Ne publiez jamais le port H2, Ollama ou Qdrant sur Internet.

## Limites de cette tranche

Cette tranche fournit l'authentification JWT et l'isolation par propriétaire de projet au backend. Elle ne fournit pas encore :
- l'écran de connexion OIDC/PKCE et le renouvellement des jetons dans React ;
- les invitations, groupes, équipes ou rôles de collaboration par projet ;
- les migrations d'attribution des projets historiques ;
- une validation complète des audiences/claims propres à chaque fournisseur au-delà de l'issuer et de l'audience API ;
- une revue de sécurité indépendante ou une certification de conformité.

Le profil local reste une aide au développement et ne doit pas être exposé à des utilisateurs non fiables.
