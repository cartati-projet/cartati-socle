package com.bankati.user.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.bankati.user.domain.Role;
import com.bankati.user.exception.UnauthenticatedException;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/**
 * Émet et vérifie les JWT (jetons signés HS256).
 *
 * Le jeton contient : sub = identifiant de l'utilisateur, role, iat (émission) et exp (expiration).
 * La signature est calculée avec une clé secrète connue seulement des services (JWT_SECRET) :
 * un client ne peut donc pas fabriquer ni modifier un jeton.
 *
 * Le jeton ne contient jamais de mot de passe, de CIN ni de donnée sensible, et n'est jamais journalisé.
 */
@Component
public class JwtService {

    private static final String ROLE_CLAIM = "role";
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey key;
    private final JwtParser parser;
    private final Duration validity;

    public JwtService(@Value("${bankati.jwt.secret}") String secret,
                      @Value("${bankati.jwt.expiration-minutes:30}") long expirationMinutes) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET doit contenir au moins " + MIN_SECRET_BYTES + " caractères");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.parser = Jwts.parser().verifyWith(key).build();
        this.validity = Duration.ofMinutes(expirationMinutes);
    }

    public String generate(UUID userId, Role role) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(userId.toString())
                .claim(ROLE_CLAIM, role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(validity)))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    /**
     * Vérifie la signature et l'expiration, puis renvoie l'identifiant de l'utilisateur.
     * Jeton falsifié, expiré, mal formé ou non signé : UnauthenticatedException (401).
     */
    public UUID parseUserId(String token) {
        try {
            Claims claims = parser.parseSignedClaims(token).getPayload();
            return UUID.fromString(claims.getSubject());
        } catch (JwtException | IllegalArgumentException e) {
            throw new UnauthenticatedException();
        }
    }

    public long expiresInSeconds() {
        return validity.toSeconds();
    }
}
