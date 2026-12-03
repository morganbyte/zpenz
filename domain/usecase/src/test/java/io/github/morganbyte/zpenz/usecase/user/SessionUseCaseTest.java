package io.github.morganbyte.zpenz.usecase.user;

import io.github.morganbyte.zpenz.model.user.AccessToken;
import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.EmailAlreadyRegisteredException;
import io.github.morganbyte.zpenz.model.user.InvalidCredentialsException;
import io.github.morganbyte.zpenz.model.user.InvalidSessionException;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.model.user.RefreshToken;
import io.github.morganbyte.zpenz.model.user.User;
import io.github.morganbyte.zpenz.model.user.UserId;
import io.github.morganbyte.zpenz.model.user.gateways.PasswordHasher;
import io.github.morganbyte.zpenz.model.user.gateways.SessionRepository;
import io.github.morganbyte.zpenz.model.user.gateways.UserRepository;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionUseCaseTest {

    private static final Email EMAIL = new Email("ana@example.com");
    private static final String PASSWORD = "una clave bien larga";

    private final Map<Email, UserRepository.Credentials> stored = new HashMap<>();
    private final Map<RefreshToken, UserId> live = new HashMap<>();
    private String lastHashChecked;

    private final UserRepository users = new UserRepository() {
        @Override
        public void add(User user, String passwordHash) {
            if (stored.putIfAbsent(user.email(), new Credentials(user, passwordHash)) != null) {
                throw new EmailAlreadyRegisteredException();
            }
        }

        @Override
        public Optional<Credentials> findByEmail(Email email) {
            return Optional.ofNullable(stored.get(email));
        }
    };

    private final PasswordHasher hasher = new PasswordHasher() {
        @Override
        public String hash(String password) {
            return "hash:" + password;
        }

        @Override
        public boolean matches(String password, String hash) {
            lastHashChecked = hash;
            return hash.equals("hash:" + password);
        }

        @Override
        public String decoyHash() {
            return "hash:senuelo";
        }
    };

    private final SessionRepository sessions = new SessionRepository() {
        @Override
        public void open(UserId user, RefreshToken token, Duration lifetime) {
            live.put(token, user);
        }

        @Override
        public Optional<UserId> rotate(RefreshToken current, RefreshToken next, Duration lifetime) {
            Optional<UserId> user = Optional.ofNullable(live.remove(current));
            user.ifPresent(u -> live.put(next, u));
            return user;
        }

        @Override
        public void close(RefreshToken token) {
            live.remove(token);
        }
    };

    private final RegisterUserUseCase register = new RegisterUserUseCase(users, hasher);
    private final SessionUseCase session = new SessionUseCase(users, hasher, sessions,
            user -> new AccessToken("jwt-" + user.value(), Duration.ofMinutes(15)));

    @Test
    void logsInRenewsAndLogsOut() {
        User user = register.register(EMAIL, new Password(PASSWORD));

        Tokens first = session.login(EMAIL, PASSWORD);
        Tokens second = session.refresh(first.refresh());

        assertThat(first.access().value()).isEqualTo("jwt-" + user.id().value());
        assertThat(second.refresh()).isNotEqualTo(first.refresh());
        assertThatThrownBy(() -> session.refresh(first.refresh())).isInstanceOf(InvalidSessionException.class);
        session.logout(second.refresh());
        assertThatThrownBy(() -> session.refresh(second.refresh())).isInstanceOf(InvalidSessionException.class);
    }

    @Test
    void anUnknownEmailStillChecksAPassword() {
        assertThatThrownBy(() -> session.login(EMAIL, "senuelo")).isInstanceOf(InvalidCredentialsException.class);
        assertThat(lastHashChecked).isEqualTo("hash:senuelo");
    }

    @Test
    void rejectsAWrongPasswordAndARepeatedEmail() {
        register.register(EMAIL, new Password(PASSWORD));

        assertThatThrownBy(() -> session.login(EMAIL, "otra")).isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> register.register(new Email(" ANA@example.com "), new Password(PASSWORD)))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
    }

    @Test
    void checksEmailsAndPasswordsAndHidesSecrets() {
        for (String bad : new String[]{"", "ana", "ana@", "@example.com", "a b@example.com", "a@b@c", "a".repeat(250) + "@b.co"}) {
            assertThatIllegalArgumentException().as(bad).isThrownBy(() -> new Email(bad));
        }
        assertThatIllegalArgumentException().isThrownBy(() -> new Password("x".repeat(11)));
        assertThatIllegalArgumentException().isThrownBy(() -> new Password("x".repeat(73)));
        assertThat(new Password("x".repeat(72)).toString()).doesNotContain("xx");
        RefreshToken token = RefreshToken.random();
        assertThat(token.toString()).doesNotContain(token.value());
        assertThat(token.hash()).matches("[0-9a-f]{64}").isEqualTo(new RefreshToken(token.value()).hash());
    }
}
