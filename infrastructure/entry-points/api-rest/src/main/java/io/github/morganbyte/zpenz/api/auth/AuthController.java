package io.github.morganbyte.zpenz.api.auth;

import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.model.user.RefreshToken;
import io.github.morganbyte.zpenz.model.user.User;
import io.github.morganbyte.zpenz.usecase.user.RegisterUserUseCase;
import io.github.morganbyte.zpenz.usecase.user.SessionUseCase;
import io.github.morganbyte.zpenz.usecase.user.Tokens;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Registro y sesiones (ADR-0010). Estas rutas no exigen token. */
@RestController
@RequestMapping("/api/v1/auth")
@SecurityRequirements
@Tag(name = "Usuarios", description = "Registro e inicio de sesión. No exigen token ni `Idempotency-Key`.")
public class AuthController {

    private final RegisterUserUseCase registerUser;
    private final SessionUseCase sessions;
    private final AttemptLimiter limiter;

    public AuthController(RegisterUserUseCase registerUser, SessionUseCase sessions, AttemptLimiter limiter) {
        this.registerUser = registerUser;
        this.sessions = sessions;
        this.limiter = limiter;
    }

    @Schema(name = "RegisterRequest")
    public record RegisterRequest(
            @NotBlank(message = "es obligatorio") @Size(max = Email.MAX_LENGTH, message = "no puede pasar de {max} caracteres")
            @Schema(example = "ana@example.com") String email,
            @NotBlank(message = "es obligatoria") @Size(min = Password.MIN_LENGTH, max = Password.MAX_BYTES, message = "debe tener de {min} a {max} caracteres")
            String password) {

        @Override
        public String toString() {
            return "RegisterRequest[oculto]";
        }
    }

    @Schema(name = "LoginRequest")
    public record LoginRequest(
            @NotBlank(message = "es obligatorio") @Size(max = Email.MAX_LENGTH, message = "no puede pasar de {max} caracteres")
            @Schema(example = "ana@example.com") String email,
            @NotBlank(message = "es obligatoria") @Size(max = Password.MAX_BYTES, message = "no puede pasar de {max} caracteres")
            String password) {

        @Override
        public String toString() {
            return "LoginRequest[oculto]";
        }
    }

    @Schema(name = "RefreshRequest")
    public record RefreshRequest(
            @NotBlank(message = "es obligatorio") @Size(max = 100, message = "no puede pasar de {max} caracteres")
            String refreshToken) {

        @Override
        public String toString() {
            return "RefreshRequest[oculto]";
        }
    }

    @Schema(name = "User")
    public record UserResponse(UUID id, String email) {
    }

    @Schema(name = "Tokens")
    public record TokensResponse(
            String accessToken,
            @Schema(description = "Segundos que dura el access token.", example = "900") long expiresIn,
            @Schema(description = "Sirve una sola vez. Cada renovación entrega otro.") String refreshToken) {

        static TokensResponse of(Tokens tokens) {
            return new TokensResponse(tokens.access().value(), tokens.access().lifetime().toSeconds(),
                    tokens.refresh().value());
        }

        @Override
        public String toString() {
            return "TokensResponse[oculto]";
        }
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "register", summary = "Registrarse")
    @ApiResponse(responseCode = "201", description = "Usuario creado.")
    @ApiResponse(responseCode = "400", description = "`validation-failed` o `invalid-request`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "`email-already-registered`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "429", description = "`too-many-attempts`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        Email email = new Email(request.email());
        Password password = new Password(request.password());
        limiter.register();
        User user = registerUser.register(email, password);
        return new UserResponse(user.id().value(), user.email().value());
    }

    @PostMapping("/login")
    @Operation(operationId = "login", summary = "Iniciar sesión")
    @ApiResponse(responseCode = "200", description = "Los tokens de la sesión.")
    @ApiResponse(responseCode = "400", description = "`validation-failed` o `invalid-request`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "`invalid-credentials`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "429", description = "`too-many-attempts`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public TokensResponse login(@Valid @RequestBody LoginRequest request) {
        Email email = new Email(request.email());
        limiter.login(email.value());
        Tokens tokens = sessions.login(email, request.password());
        limiter.loginSucceeded(email.value());
        return TokensResponse.of(tokens);
    }

    @PostMapping("/refresh")
    @Operation(operationId = "refresh", summary = "Renovar la sesión",
            description = "Usar dos veces el mismo refresh token cierra la sesión: pudo ser robado.")
    @ApiResponse(responseCode = "200", description = "Tokens nuevos.")
    @ApiResponse(responseCode = "400", description = "`validation-failed` o `invalid-request`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "`invalid-session`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public TokensResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return TokensResponse.of(sessions.refresh(new RefreshToken(request.refreshToken())));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "logout", summary = "Cerrar la sesión",
            description = "El access token sigue sirviendo hasta que venza.")
    @ApiResponse(responseCode = "204", description = "Sesión cerrada.")
    @ApiResponse(responseCode = "400", description = "`validation-failed` o `invalid-request`.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    public void logout(@Valid @RequestBody RefreshRequest request) {
        sessions.logout(new RefreshToken(request.refreshToken()));
    }
}
