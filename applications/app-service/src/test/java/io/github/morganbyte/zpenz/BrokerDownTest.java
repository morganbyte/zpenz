package io.github.morganbyte.zpenz;

import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.usecase.event.ActivityUseCase;
import io.github.morganbyte.zpenz.usecase.ledger.CreateAccountUseCase;
import io.github.morganbyte.zpenz.usecase.user.RegisterUserUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** Sin RabbitMQ la aplicación arranca, el libro funciona y los eventos esperan (ADR-0011). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "RABBITMQ_URL=amqp://localhost:1")
@Import(PostgresTestConfiguration.class)
class BrokerDownTest {

    @LocalServerPort
    private int port;
    @Autowired
    private RegisterUserUseCase registerUser;
    @Autowired
    private CreateAccountUseCase createAccount;
    @Autowired
    private ActivityUseCase activity;
    @Autowired
    private JdbcClient jdbc;

    @Test
    void theLedgerKeepsWorkingAndTheEventWaits() throws Exception {
        OwnerId ana = new OwnerId(registerUser.register(new Email("ana@example.com"),
                new Password("una clave bien larga")).id().value());

        createAccount.create(ana, "Efectivo", AccountType.ASSET);
        Thread.sleep(1000);

        assertThat(jdbc.sql("SELECT count(*) FROM outbox WHERE sent_at IS NULL").query(Long.class).single()).isEqualTo(1);
        assertThat(activity.latest(ana, 10)).isEmpty();
        HttpResponse<String> health = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("UP");
    }
}
