# Frontend third-party notices

The frontend directly depends on the following OIDC libraries. Their licenses apply to those packages and are not replaced by this repository's Apache-2.0 license.

| Package | Locked version | License | Purpose |
|---|---:|---|---|
| [oidc-client-ts](https://www.npmjs.com/package/oidc-client-ts) | 3.5.0 | Apache-2.0 | OpenID Connect client, Authorization Code + PKCE, token/session lifecycle |
| [react-oidc-context](https://www.npmjs.com/package/react-oidc-context) | 3.3.1 | MIT | React context and hooks for the OIDC client |
| [jwt-decode](https://www.npmjs.com/package/jwt-decode) | 4.0.0 | MIT | Transitive dependency of `oidc-client-ts` |

Exact package versions, integrity hashes and transitive dependencies are recorded in [package-lock.json](package-lock.json). The original license texts are distributed inside the corresponding npm packages under their `LICENSE` files.

Do not remove or alter third-party notices when redistributing the frontend bundle. Recheck this inventory whenever the lockfile changes.
