package io.github.morganbyte.zpenz.usecase.user;

import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.EmailAlreadyRegisteredException;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.model.user.User;
import io.github.morganbyte.zpenz.model.user.UserId;
import io.github.morganbyte.zpenz.model.user.gateways.PasswordHasher;
import io.github.morganbyte.zpenz.model.user.gateways.UserRepository;

import java.util.Objects;

/** Registra a una persona. */
public class RegisterUserUseCase {

    private final UserRepository users;
    private final PasswordHasher hasher;

    public RegisterUserUseCase(UserRepository users, PasswordHasher hasher) {
        this.users = Objects.requireNonNull(users);
        this.hasher = Objects.requireNonNull(hasher);
    }

    /** @throws EmailAlreadyRegisteredException si el correo ya está en uso */
    public User register(Email email, Password password) {
        User user = new User(UserId.random(), email);
        users.add(user, hasher.hash(password.value()));
        return user;
    }
}
