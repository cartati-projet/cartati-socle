package com.bankati.user.exception;

import org.springframework.http.HttpStatus;

/** Appel interne sans jeton interne valide (en-tête X-Internal-Token). */
public class InvalidInternalTokenException extends BusinessException {

    public InvalidInternalTokenException() {
        super("UNAUTHORIZED_INTERNAL", HttpStatus.UNAUTHORIZED, "Jeton interne absent ou invalide");
    }
}
