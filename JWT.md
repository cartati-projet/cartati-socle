# Authentification JWT : ce qui a été ajouté au socle

> **Non compilé, non testé.** Ces changements ont été écrits dans un environnement où Maven Central est
> inaccessible : seule la syntaxe Java a été vérifiée. Lancez `mvn test` avant de vous y fier.

## Principe
1. `POST /api/auth/login` vérifie le mot de passe et renvoie un **JWT signé** (HS256, 30 min par défaut).
2. Le client l'envoie ensuite dans `Authorization: Bearer <token>`.
3. La **gateway** vérifie la signature et l'expiration, et répond **401** sans appeler le service si le jeton est
   absent, falsifié ou expiré.
4. `user-service` **revérifie** le jeton lui-même (un appel direct sur le port 8081 n'est pas non plus accessible sans jeton).
5. Le rôle et l'état du compte sont **relus en base** à chaque requête : un compte bloqué perd l'accès tout de suite.

L'en-tête `X-User-Id` **n'est plus utilisé** nulle part. L'envoyer ne donne aucun accès.

## Fichiers modifiés ou ajoutés
| Fichier | Changement |
|---|---|
| `pom.xml` (parent) | version et gestion de jjwt 0.12.6 |
| `user-service/pom.xml`, `gateway-service/pom.xml` | dépendances jjwt (la gateway ajoute aussi `spring-boot-starter-test`) |
| `user-service/.../security/JwtService.java` | **nouveau** : génération et vérification des jetons |
| `user-service/.../security/CurrentUserProvider.java` | lit le jeton au lieu de `X-User-Id` ; `identify` (jeton seul) et `resolve` (jeton + compte) |
| `user-service/.../dto/LoginResponse.java` | ajoute `token` et `expiresInSeconds` |
| `user-service/.../service/AuthService.java` | émet le jeton ; `change-password` refuse un compte bloqué |
| `user-service/.../web/UserController.java`, `AuthController.java` | en-tête `Authorization` à la place de `X-User-Id` ; schéma Swagger `bearerAuth` |
| `user-service/.../config/OpenApiConfig.java` | bouton « Authorize » dans Swagger UI |
| `gateway-service/.../filter/JwtAuthenticationFilter.java` | **nouveau** : vérification du jeton à l'entrée |
| `application.yml` (user-service, gateway) | `bankati.jwt.secret` (variable `JWT_SECRET`, sans valeur par défaut) |
| `.env.example` | variable `JWT_SECRET` |
| Tests | `JwtServiceTest` (5), `JwtAuthenticationFilterTest` (6), `AuthFlowIntegrationTest` réécrit (8 tests) |

## Routes publiques de la gateway
`POST /api/auth/login`, `/actuator/health` et les requêtes `OPTIONS` (CORS). Tout le reste exige un jeton valide.

## Configuration
La **même** clé doit être donnée aux deux services (au moins 32 caractères, jamais dans le code ni dans Git) :
```
openssl rand -base64 48          # génère une clé
export JWT_SECRET=<la clé>       # dans le terminal de CHAQUE service (user-service ET gateway-service)
```
Sans `JWT_SECRET`, les services refusent de démarrer (volontaire : pas de clé par défaut).

## Utilisation
```
# 1. connexion
curl -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" \
  -d '{"phoneNumber":"0600000000","password":"<ADMIN_PASSWORD>"}'
# -> {"userId":"...","role":"ADMIN","passwordChangeRequired":true,"token":"eyJ...","expiresInSeconds":1800}

# 2. appel authentifié
curl http://localhost:8080/api/users/me -H "Authorization: Bearer eyJ..."
```
Le jeton reçu avec `passwordChangeRequired: true` ne sert qu'à appeler `change-password` ; il faut ensuite se reconnecter.

## Limites connues (à discuter)
- **Clé partagée (HS256)** : tout service qui vérifie un jeton connaît la clé, donc pourrait aussi en fabriquer. Pour 3 équipes c'est acceptable ; une clé asymétrique (RS256) serait plus propre.
- **Pas de refresh token** : à l'expiration (30 min), l'utilisateur se reconnecte.
- **Pas de révocation** avant expiration, sauf le blocage du compte (relu en base).
- **Les services des autres équipes** devront aussi vérifier le jeton (copier `JwtService`, ou un module commun) ; en attendant, ils ne sont protégés que par la gateway : ne publiez que le port 8080.
- Le rôle `MERCHANT` (commerçant) est ajouté : un agent peut créer des clients et des commerçants.
