# Sprint 0 : notes

## 1. Parcours d'une requête (ex. GET /api/users/me)
1. Le client appelle la **gateway** (port 8080).
2. `CorrelationIdFilter` (gateway) ajoute un identifiant de corrélation, repris dans les logs.
3. La route `/api/users/**` envoie la requête vers `lb://user-service` : **Eureka** donne l'adresse réelle.
4. `user-service` : `CorrelationIdFilter` -> `UserController` (en-tête `X-User-Id`, DTO validé).
5. `CurrentUserProvider.resolve` charge l'utilisateur (existe, non bloqué, mot de passe changé).
6. `requireAnyRole` contrôle le rôle, puis `UserService` applique les règles métier.
7. `UserRepository` (Spring Data JPA) -> PostgreSQL ; `UserMapper` -> DTO ; erreurs -> `GlobalExceptionHandler` (RFC 7807 + champ `code`).

## 2. Pourquoi X-User-Id n'est pas sûr
L'en-tête est envoyé par l'appelant lui-même : il suffit de connaître (ou deviner) l'UUID d'un administrateur
pour agir comme lui. Rien ne prouve l'identité (pas de signature, pas de token). À remplacer par un JWT signé,
vérifié côté serveur.

## 3. Bug corrigé : rôle mal vérifié
`UserService.checkCreationAllowed` n'interdisait à un AGENT que la création d'un ADMIN : un agent pouvait
donc créer d'autres agents, contrairement à la règle documentée (un agent ne crée que des clients).
Corrigé : `requestedRole != Role.CLIENT`. Tests : `agent_cannot_create_another_agent`,
`agent_cannot_create_an_agent_through_the_api`.

## 4. Fonctionnalité : blocage après 5 échecs
- `User.failedLoginAttempts` + `registerFailedLogin()` / `resetFailedLogins()` (règle portée par l'entité).
- `AuthService.login` est `@Transactional(noRollbackFor = InvalidCredentialsException.class)` :
  sans cela, l'exception annule la transaction et le compteur n'est jamais enregistré.
- Le 6e essai, même avec le bon mot de passe, renvoie `ACCOUNT_BLOCKED` (403).
- Limite : aucun endpoint pour débloquer un compte.
