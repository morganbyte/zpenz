package io.github.morganbyte.zpenz.model.user;

public class InvalidSessionException extends RuntimeException {

    public InvalidSessionException() {
        super("La sesión no es válida o ya terminó");
    }
}
