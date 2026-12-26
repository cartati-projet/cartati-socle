# CARTATI : socle commun

Dépôt du **socle** fourni à tous : `discovery-service` (Eureka, 8761), `gateway-service` (8080, seul point d'entrée public),
`user-service` (8081, comptes, connexion, JWT, rôles `ADMIN`, `AGENT`, `CLIENT`, **`MERCHANT`**).

## Ce qui a changé par rapport au socle d'origine
| Changement | Pourquoi |
|---|---|
| Rôle **`MERCHANT`** (commerçant) ; un agent peut créer des clients **et** des commerçants | l'équipe A en a besoin ; son identifiant (`sub` du JWT) sert d'identifiant commerçant |
| `GET /internal/users/{id}` (jeton `X-Internal-Token`) | l'émetteur (équipe C) y lit l'identité d'un porteur |
| Routes de la gateway : `/api/acquirer/**`, `/api/merchant/**`, `/api/switch/**`, `/api/clearing/**`, `/api/issuer/**`, `/api/reconciliation/**` | une route par service exposé ; **`/internal/**` n'est routé nulle part** |
| Authentification JWT (voir `JWT.md`) | la gateway vérifie la signature, chaque service revérifie |

## Lancer
```bash
cp .env.example .env     # remplir (JWT_SECRET et INTERNAL_API_TOKEN : les MÊMES dans tous les dépôts)
docker compose up -d --build
```
Premier compte : l'administrateur défini par `ADMIN_PHONE` / `ADMIN_PASSWORD` (mot de passe à changer à la première connexion).
Il crée des agents ; un agent crée des clients (porteurs) et des commerçants.

## Brancher les équipes
Chaque équipe a son dépôt et son `docker-compose.yml` pour travailler seule. Pour un environnement commun, les services de
chaque équipe pointent vers **le même** Eureka (`EUREKA_URL`) et utilisent les **mêmes** `JWT_SECRET` et `INTERNAL_API_TOKEN` ;
la gateway les trouve par leur nom. Un service ne doit jamais être joignable depuis l'extérieur autrement que par la gateway.

## Vérification
Le socle d'origine passait ses tests chez ses auteurs. Les modifications ci-dessus ont seulement été vérifiées par une analyse
de syntaxe Java : **lancez `mvn -B verify` avant tout**.

## CI/CD
Voir `CICD.md` : `ci.yml` (tests et construction des images à chaque pull request) et `cd.yml` (publication des images et déploiement quand la CI est verte). Un `Dockerfile` par service, dans son dossier.
