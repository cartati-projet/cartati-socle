package com.bankati.user.dto;

import java.util.UUID;

import com.bankati.user.domain.Role;

/**
 * Réponse à une connexion réussie.
 *
 * Le client envoie ensuite le jeton dans l'en-tête « Authorization: Bearer &lt;token&gt; ».
 *
 * @param passwordChangeRequired si vrai, seul le changement de mot de passe est autorisé
 * @param token                  JWT signé
 * @param expiresInSeconds       durée de validité du jeton
 */
public record LoginResponse(
        UUID userId,
        Role role,
        boolean passwordChangeRequired,
        String token,
        long expiresInSeconds
) {
}
