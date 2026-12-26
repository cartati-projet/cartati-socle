package com.bankati.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import reactor.core.publisher.Mono;

class JwtAuthenticationFilterTest {

    private static final String SECRET = "cle-de-test-uniquement-minimum-32-caracteres-0123456789";

    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(SECRET);
    private final AtomicBoolean forwarded = new AtomicBoolean(false);
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(true);
        return Mono.empty();
    };

    @Test
    void valid_token_is_forwarded() {
        MockServerWebExchange exchange = get("/api/users/me", "Bearer " + token(SECRET, 60_000));

        filter.filter(exchange, chain).block();

        assertThat(forwarded).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    void missing_token_is_rejected_with_401() {
        MockServerWebExchange exchange = get("/api/users/me", null);

        filter.filter(exchange, chain).block();

        assertThat(forwarded).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void token_signed_with_another_key_is_rejected() {
        MockServerWebExchange exchange = get("/api/users/me",
                "Bearer " + token("une-autre-cle-secrete-de-plus-de-32-caracteres-xyz", 60_000));

        filter.filter(exchange, chain).block();

        assertThat(forwarded).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void expired_token_is_rejected() {
        MockServerWebExchange exchange = get("/api/users/me", "Bearer " + token(SECRET, -60_000));

        filter.filter(exchange, chain).block();

        assertThat(forwarded).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void forged_x_user_id_header_alone_is_rejected() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/users/me").header("X-User-Id", "n-importe-quoi").build());

        filter.filter(exchange, chain).block();

        assertThat(forwarded).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void login_is_public() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/login").build());

        filter.filter(exchange, chain).block();

        assertThat(forwarded).isTrue();
    }

    private static MockServerWebExchange get(String path, String authorization) {
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest.get(path);
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return MockServerWebExchange.from(builder.build());
    }

    private static String token(String secret, long validityMillis) {
        SecretKey key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject("3f2b8c1e-9a47-4d1b-8e6a-0c5d7f1a2b34")
                .claim("role", "ADMIN")
                .issuedAt(new Date(now))
                .expiration(new Date(now + validityMillis))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }
}
