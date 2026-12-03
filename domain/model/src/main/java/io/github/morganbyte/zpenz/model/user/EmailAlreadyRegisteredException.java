package io.github.morganbyte.zpenz.model.user;

public class EmailAlreadyRegisteredException extends RuntimeException {

    public EmailAlreadyRegisteredException() {
        super("Ya existe un usuario con ese correo");
    }
}
