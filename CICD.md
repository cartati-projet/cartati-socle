# CI/CD (socle)

Deux fichiers, dans `.github/workflows/` :

| Fichier | Rôle | Quand |
|---|---|---|
| `ci.yml` (**CI**, intégration continue) | vérifier que le code est bon | chaque pull request et chaque push sur `main` |
| `cd.yml` (**CD**, déploiement continu) | publier les images et déployer | automatiquement quand la CI est **verte** sur `main` ; à la main depuis l'onglet Actions |

Un dépôt GitHub par équipe, une branche par sujet, pull request relue par un autre membre, puis fusion dans `main`.

## CI : ce qu'elle vérifie
| Job | Ce qu'il fait |
|---|---|
| `backend` | `mvn verify` : compile tous les modules et lance tous les tests (H2 en mémoire, aucun secret) |
| `images` | construit **chaque Dockerfile** (discovery-service, gateway-service, user-service) **sans rien publier** : une erreur de Dockerfile bloque la pull request |

## CD : ce qu'il fait
| Job | Ce qu'il fait |
|---|---|
| `publier` | une image par service (gateway-service, user-service, discovery-service), publiée sur `ghcr.io/<organisation>/<dépôt>/<service>` avec deux étiquettes : le **commit** (`:<sha>`, version exacte) et `:latest`. Lancé à la main, le champ « version » ajoute par exemple `:v1.0.0`. |
| `deployer` | se connecte en SSH au serveur commun, tire les nouvelles images et relance **seulement** ces services. Ignoré (sans échec) tant que le secret `DEPLOY_HOST` n'existe pas. |

Le CD ne se lance jamais si la CI est rouge. Pour revenir en arrière : relancer le CD sur un ancien commit, ou sur le serveur `TAG=<ancien sha> docker compose up -d --no-build --no-deps <service>`.

## Un Dockerfile par service
Chaque dossier de service a son `Dockerfile` ; la construction part de la **racine du dépôt** (le `pom.xml` parent s'y trouve) :
```bash
docker build -f gateway-service/Dockerfile -t gateway-service .
```
Il ne copie que le pom parent et le code de ce service : une modification dans un autre service n'invalide pas son image. Chaque service est donc construit, versionné, publié et déployé indépendamment.

## Secrets (jamais dans le code)
À créer dans GitHub, *Settings → Environments → commun → Secrets* (uniquement pour activer le déploiement) :
- `DEPLOY_HOST` : adresse du serveur commun
- `DEPLOY_USER` : compte de déploiement
- `DEPLOY_SSH_KEY` : clé privée SSH dédiée au déploiement
- `DEPLOY_KNOWN_HOSTS` : empreinte du serveur (`ssh-keyscan <hôte>`)

Publier les images n'exige aucun secret : le jeton fourni par GitHub suffit. Les secrets applicatifs (`JWT_SECRET`, `INTERNAL_API_TOKEN`, clés, mots de passe) restent dans le `.env` **du serveur**.

## Préparer le serveur commun (une seule fois)
```bash
sudo mkdir -p /opt/cartati && cd /opt/cartati
# y copier docker-compose.yml et .env de ce dépôt, puis dans .env ajouter :
#   IMAGE_PREFIX=ghcr.io/<organisation>/cartati-socle      (minuscules)
docker login ghcr.io                       # compte GitHub + jeton avec droit « read:packages »
docker compose up -d postgres rabbitmq     # l'infrastructure ; les services, eux, sont déployés par le CD
```
Le même `docker-compose.yml` sert en local (il construit les images) et sur le serveur (il tire celles du registre, grâce à `IMAGE_PREFIX` et `TAG`).
Si les images sont privées, le serveur doit pouvoir les lire (le CD se connecte au registre avant de tirer).

## Ce qui reste à décider avec l'enseignant ou le référent DevOps
- Le serveur commun : qui l'héberge, et quel registre d'images est accepté (ghcr ou autre).
- Un référent DevOps par équipe (exigé par le cahier des charges).
- Protection de `main` : pull request obligatoire, CI verte obligatoire (Settings → Branches).

## Limites
Ces pipelines n'ont jamais été exécutés : GitHub Actions et Docker ne sont pas disponibles là où ils ont été écrits. Seule la validité du YAML a été vérifiée. Le premier push servira de vrai test.
