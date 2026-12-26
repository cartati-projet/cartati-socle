package com.bankati.user.dto;

import java.util.UUID;

import com.bankati.user.domain.Role;
import com.bankati.user.domain.User;
import com.bankati.user.domain.UserStatus;

/**
 * Vue minimale d'un utilisateur pour les autres services (contrat issuer-user.openapi.yaml).
 * Ne contient ni téléphone, ni e-mail, ni CIN, ni hash de mot de passe.
 */
public record InternalUserResponse(UUID id, Role role, UserStatus status, String firstName, String lastName) {

    public static InternalUserResponse from(User user) {
        return new InternalUserResponse(user.getId(), user.getRole(), user.getStatus(),
                user.getFirstName(), user.getLastName());
    }
}
