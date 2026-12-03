package io.github.morganbyte.zpenz.api.auth;

public class TooManyAttemptsException extends RuntimeException {

    public TooManyAttemptsException() {
        super("Demasiados intentos. Espere unos minutos");
    }
}
