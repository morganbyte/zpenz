package io.github.morganbyte.zpenz.model.user.gateways;

import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.EmailAlreadyRegisteredException;
import io.github.morganbyte.zpenz.model.user.User;

import java.util.Optional;

/** Puerto de los usuarios. */
public interface UserRepository {

    /** Un usuario con el hash de su contraseña. */
    record Credentials(User user, String passwordHash) {

        @Override
        public String toString() {
            return "Credentials[" + user.id().value() + "]";
        }
    }

    /** @throws EmailAlreadyRegisteredException si el correo ya está en uso */
    void add(User user, String passwordHash);

    Optional<Credentials> findByEmail(Email email);
}
