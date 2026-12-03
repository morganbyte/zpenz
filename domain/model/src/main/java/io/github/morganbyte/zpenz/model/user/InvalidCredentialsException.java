package io.github.morganbyte.zpenz.model.user;

public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("El correo o la contraseña no son correctos");
    }
}
