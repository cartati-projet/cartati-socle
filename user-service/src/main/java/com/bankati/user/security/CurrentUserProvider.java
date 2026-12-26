package com.bankati.user.security;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.user.domain.User;
import com.bankati.user.exception.AccountBlockedException;
import com.bankati.user.exception.PasswordChangeRequiredException;
import com.bankati.user.exception.UnauthenticatedException;
import com.bankati.user.repository.UserRepository;

/**
 * Identifie l'utilisateur à l'origine d'une requête à partir du JWT
 * envoyé dans l'en-tête « Authorization: Bearer &lt;jeton&gt; ».
 *
 * Le jeton prouve l'identité (signature vérifiée), mais le rôle et l'état du compte
 * sont relus en base à chaque requête : un compte bloqué perd son accès immédiatement,
 * sans attendre l'expiration du jeton.
 */
@Component
public class CurrentUserProvider {

    private static final String BEARER_PREFIX = "Bearer ";

    private final UserRepository userRepository;
    private final JwtService jwtService;

    public CurrentUserProvider(UserRepository userRepository, JwtService jwtService) {
        this.userRepository = userRepository;
        this.jwtService = jwtService;
    }

    /**
     * Vérifie uniquement le jeton et renvoie l'identifiant de l'utilisateur.
     * Utilisé par change-password, accessible avec un mot de passe provisoire.
     */
    public UUID identify(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            throw new UnauthenticatedException();
        }
        return jwtService.parseUserId(authorizationHeader.substring(BEARER_PREFIX.length()).trim());
    }

    /**
     * Retrouve l'utilisateur et vérifie qu'il peut agir :
     * jeton valide, compte existant, non bloqué, et mot de passe provisoire déjà changé.
     */
    @Transactional(readOnly = true)
    public AuthenticatedUser resolve(String authorizationHeader) {
        UUID userId = identify(authorizationHeader);
        User user = userRepository.findById(userId).orElseThrow(UnauthenticatedException::new);
        if (user.isBlocked()) {
            throw new AccountBlockedException();
        }
        if (user.isMustChangePassword()) {
            throw new PasswordChangeRequiredException();
        }
        return new AuthenticatedUser(user.getId(), user.getRole());
    }
}
