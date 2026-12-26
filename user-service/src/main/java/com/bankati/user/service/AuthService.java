package com.bankati.user.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bankati.user.domain.User;
import com.bankati.user.dto.ChangePasswordRequest;
import com.bankati.user.dto.LoginRequest;
import com.bankati.user.dto.LoginResponse;
import com.bankati.user.exception.AccountBlockedException;
import com.bankati.user.exception.InvalidCredentialsException;
import com.bankati.user.exception.InvalidPasswordChangeException;
import com.bankati.user.repository.UserRepository;
import com.bankati.user.security.JwtService;

/**
 * Vérification des identifiants et changement de mot de passe.
 *
 * La connexion vérifie le mot de passe puis émet un JWT (voir JwtService).
 */
@Service
@Transactional(readOnly = true)
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    /**
     * noRollbackFor est indispensable : sans lui, l'exception InvalidCredentialsException
     * annulerait la transaction et le compteur d'échecs ne serait jamais enregistré.
     */
    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public LoginResponse login(LoginRequest request) {
        // Même erreur que le login soit inconnu ou le mot de passe faux :
        // on ne révèle pas quels numéros existent.
        User user = userRepository.findByPhoneNumber(request.phoneNumber())
                .orElseThrow(InvalidCredentialsException::new);

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            user.registerFailedLogin();
            if (user.isBlocked()) {
                log.warn("Compte bloqué après {} échecs de connexion id={}", User.MAX_FAILED_LOGIN_ATTEMPTS, user.getId());
            } else {
                log.info("Échec de connexion pour l'utilisateur id={}", user.getId());
            }
            throw new InvalidCredentialsException();
        }
        if (user.isBlocked()) {
            throw new AccountBlockedException();
        }

        user.resetFailedLogins();
        log.info("Connexion réussie id={} role={}", user.getId(), user.getRole());
        String token = jwtService.generate(user.getId(), user.getRole());
        return new LoginResponse(user.getId(), user.getRole(), user.isMustChangePassword(),
                token, jwtService.expiresInSeconds());
    }

    @Transactional
    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId).orElseThrow(InvalidCredentialsException::new);

        // Un compte bloqué garde un jeton valide jusqu'à son expiration : on le refuse ici aussi
        if (user.isBlocked()) {
            throw new AccountBlockedException();
        }
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new InvalidPasswordChangeException("Le nouveau mot de passe doit être différent de l'actuel");
        }

        user.changePassword(passwordEncoder.encode(request.newPassword()));
        log.info("Mot de passe changé id={}", userId);
    }
}
