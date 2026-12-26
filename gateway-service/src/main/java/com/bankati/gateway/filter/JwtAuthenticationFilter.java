package com.bankati.gateway.filter;

import java.nio.charset.StandardCharsets;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import reactor.core.publisher.Mono;

/**
 * Vérifie le JWT de chaque requête avant de la transmettre à un service.
 *
 * Sont publics (sans jeton) : la connexion POST /api/auth/login, /actuator/health
 * et les requêtes OPTIONS (pré-vol CORS). Tout le reste exige « Authorization: Bearer &lt;jeton&gt; »
 * valide (signature correcte, non expiré), sinon la gateway répond 401 sans appeler le service.
 *
 * La gateway ne modifie pas l'en-tête Authorization : les services revérifient eux-mêmes le jeton
 * (défense en profondeur, un service appelé directement n'est pas non plus accessible sans jeton).
 */
@Component
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final int MIN_SECRET_BYTES = 32;

    private final JwtParser parser;

    public JwtAuthenticationFilter(@Value("${bankati.jwt.secret}") String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET doit contenir au moins " + MIN_SECRET_BYTES + " caractères");
        }
        SecretKey key = Keys.hmacShaKeyFor(bytes);
        this.parser = Jwts.parser().verifyWith(key).build();
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (isPublic(request)) {
            return chain.filter(exchange);
        }

        String authorization = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            return reject(exchange, "Jeton manquant");
        }
        try {
            parser.parseSignedClaims(authorization.substring(BEARER_PREFIX.length()).trim());
        } catch (JwtException | IllegalArgumentException e) {
            return reject(exchange, "Jeton invalide ou expiré");
        }
        return chain.filter(exchange);
    }

    private boolean isPublic(ServerHttpRequest request) {
        String path = request.getPath().value();
        HttpMethod method = request.getMethod();
        return HttpMethod.OPTIONS.equals(method)
                || (HttpMethod.POST.equals(method) && path.equals("/api/auth/login"))
                || path.startsWith("/actuator/health");
    }

    /** Même format d'erreur que les services : ProblemDetail avec un champ « code » stable. */
    private Mono<Void> reject(ServerWebExchange exchange, String detail) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        String body = "{\"type\":\"about:blank\",\"title\":\"UNAUTHENTICATED\",\"status\":401,"
                + "\"detail\":\"" + detail + "\",\"code\":\"UNAUTHENTICATED\"}";
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    /** Juste après CorrelationIdFilter, pour que les refus portent déjà l'identifiant de corrélation. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
