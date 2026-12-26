package com.bankati.user.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.bankati.user.dto.InternalUserResponse;
import com.bankati.user.exception.InvalidInternalTokenException;
import com.bankati.user.exception.UserNotFoundException;
import com.bankati.user.repository.UserRepository;

import io.swagger.v3.oas.annotations.Hidden;

/**
 * Appel de service à service : l'émetteur (issuer-service) vérifie qu'un utilisateur existe, son rôle et son état.
 * Jamais routé par le gateway (il ne route que /api/auth et /api/users). Protégé par l'en-tête X-Internal-Token ;
 * si INTERNAL_API_TOKEN n'est pas configuré, tout appel est refusé.
 */
@RestController
@RequestMapping("/internal/users")
@Hidden
public class InternalUserController {

    private final UserRepository users;
    private final byte[] expectedToken;

    public InternalUserController(UserRepository users, @Value("${bankati.internal.token:}") String token) {
        this.users = users;
        this.expectedToken = token == null || token.isBlank() ? null : token.getBytes(StandardCharsets.UTF_8);
    }

    @GetMapping("/{userId}")
    @Transactional(readOnly = true)
    public InternalUserResponse get(@RequestHeader(value = "X-Internal-Token", required = false) String token,
                                    @PathVariable UUID userId) {
        boolean ok = expectedToken != null && token != null
                && MessageDigest.isEqual(expectedToken, token.getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            throw new InvalidInternalTokenException();
        }
        return users.findById(userId).map(InternalUserResponse::from).orElseThrow(() -> new UserNotFoundException(userId));
    }
}
