package com.bankati.user.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.bankati.user.domain.Role;
import com.bankati.user.exception.UnauthenticatedException;

class JwtServiceTest {

    private static final String SECRET = "cle-de-test-uniquement-minimum-32-caracteres-0123456789";

    private final JwtService jwtService = new JwtService(SECRET, 30);

    @Test
    void generated_token_gives_back_the_user_id() {
        UUID id = UUID.randomUUID();

        String token = jwtService.generate(id, Role.CLIENT);

        assertThat(jwtService.parseUserId(token)).isEqualTo(id);
    }

    @Test
    void token_signed_with_another_secret_is_rejected() {
        JwtService other = new JwtService("une-autre-cle-secrete-de-plus-de-32-caracteres-xyz", 30);
        String foreignToken = other.generate(UUID.randomUUID(), Role.ADMIN);

        assertThatThrownBy(() -> jwtService.parseUserId(foreignToken))
                .isInstanceOf(UnauthenticatedException.class);
    }

    @Test
    void expired_token_is_rejected() {
        JwtService shortLived = new JwtService(SECRET, -1);
        String expired = shortLived.generate(UUID.randomUUID(), Role.CLIENT);

        assertThatThrownBy(() -> jwtService.parseUserId(expired))
                .isInstanceOf(UnauthenticatedException.class);
    }

    @Test
    void malformed_token_is_rejected() {
        assertThatThrownBy(() -> jwtService.parseUserId("pas.un.jeton"))
                .isInstanceOf(UnauthenticatedException.class);
        assertThatThrownBy(() -> jwtService.parseUserId(""))
                .isInstanceOf(UnauthenticatedException.class);
    }

    @Test
    void too_short_secret_is_refused_at_startup() {
        assertThatThrownBy(() -> new JwtService("trop-court", 30))
                .isInstanceOf(IllegalStateException.class);
    }
}
