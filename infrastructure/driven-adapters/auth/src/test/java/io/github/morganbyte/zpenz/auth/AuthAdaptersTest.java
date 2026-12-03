package io.github.morganbyte.zpenz.auth;

import io.github.morganbyte.zpenz.model.user.UserId;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthAdaptersTest {

    private static final String SECRET = "secreto-de-prueba-0123456789abcdef";

    @Test
    void issuesTokensThatOnlyTheSameSecretAccepts() {
        JwtConfig config = new JwtConfig(SECRET);
        UserId user = UserId.random();

        String token = new JwtAccessTokens(config.jwtEncoder()).issue(user).value();
        Jwt jwt = config.jwtDecoder().decode(token);

        assertThat(jwt.getSubject()).isEqualTo(user.value().toString());
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(15));
        assertThatThrownBy(() -> new JwtConfig(SECRET + "x").jwtDecoder().decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void refusesToStartWithAWeakSecret() {
        assertThatIllegalStateException().isThrownBy(() -> new JwtConfig("corto"));
        assertThatIllegalStateException().isThrownBy(() -> new JwtConfig(" ".repeat(40)));
    }

    @Test
    void hashesPasswords() {
        BcryptPasswordHasher hasher = new BcryptPasswordHasher();
        String hash = hasher.hash("una clave bien larga");

        assertThat(hash).startsWith("$2a$10$");
        assertThat(hasher.matches("una clave bien larga", hash)).isTrue();
        assertThat(hasher.matches("otra clave", hash)).isFalse();
        assertThat(hasher.matches("una clave bien larga", hasher.decoyHash())).isFalse();
        assertThat(hasher.matches("!", "!")).isFalse();
    }
}
