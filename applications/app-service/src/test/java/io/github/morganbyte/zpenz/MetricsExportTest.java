package io.github.morganbyte.zpenz;

import com.sun.net.httpserver.HttpServer;
import io.github.morganbyte.zpenz.model.ledger.AccountType;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;
import io.github.morganbyte.zpenz.model.user.Email;
import io.github.morganbyte.zpenz.model.user.Password;
import io.github.morganbyte.zpenz.usecase.ledger.CreateAccountUseCase;
import io.github.morganbyte.zpenz.usecase.user.RegisterUserUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.assertj.core.api.Assertions.assertThat;

/** Lo que sale hacia Grafana: solo las métricas elegidas y sin datos personales (ADR-0013). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"zpenz.metrics.instance-id=123", "zpenz.metrics.token=abc", "zpenz.metrics.step=2s"})
@Import({PostgresTestConfiguration.class, RabbitTestConfiguration.class})
class MetricsExportTest {

    private static final Queue<String> BODIES = new ConcurrentLinkedQueue<>();
    private static final Queue<String> REQUESTS = new ConcurrentLinkedQueue<>();
    private static HttpServer grafana;

    @LocalServerPort
    private int port;
    @Autowired
    private MeterRegistry registry;
    @Autowired
    private RegisterUserUseCase registerUser;
    @Autowired
    private CreateAccountUseCase createAccount;

    @DynamicPropertySource
    static void grafana(DynamicPropertyRegistry properties) throws IOException {
        grafana = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        grafana.createContext("/", exchange -> {
            BODIES.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1));
            REQUESTS.add(exchange.getRequestURI() + " " + exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        grafana.start();
        properties.add("zpenz.metrics.url", () -> "http://localhost:" + grafana.getAddress().getPort() + "/otlp");
    }

    @AfterAll
    static void stop() {
        grafana.stop(0);
    }

    @Test
    void sendsOnlyChosenMetricsWithoutPersonalData() throws Exception {
        OwnerId ana = new OwnerId(registerUser.register(new Email("ana.privada@example.com"),
                new Password("una clave bien larga")).id().value());
        String account = createAccount.create(ana, "Nombre privado", AccountType.ASSET).id().value().toString();
        get("/actuator/health");
        get("/api/v1/accounts/" + account);
        get("/swagger-ui.html");

        String sent = "";
        long end = System.nanoTime() + 30_000_000_000L;
        while (System.nanoTime() < end
                && !(sent.contains("zpenz.events.sent") && sent.contains("http.server.requests"))) {
            Thread.sleep(200);
            sent = String.join("", BODIES);
        }

        assertThat(sent).contains("zpenz.ledger.operations", "account.created", "zpenz.events.sent",
                "http.server.requests", "jvm.memory.used", "hikaricp.connections.active");
        assertThat(sent).doesNotContain("ana.privada", "Nombre privado", account, ana.value().toString(), "/actuator");
        assertThat(REQUESTS).allMatch("/otlp/v1/metrics Basic MTIzOmFiYw=="::equals);
        assertThat(registry.getMeters()).extracting(meter -> meter.getId().getName()).isSubsetOf(Set.of(
                "http.server.requests", "jvm.memory.used", "jvm.memory.max", "process.cpu.usage", "process.uptime",
                "hikaricp.connections.active", "hikaricp.connections.pending", "hikaricp.connections.max",
                "zpenz.ledger.operations", "zpenz.events.sent", "zpenz.events.failed"));
    }

    private void get(String path) throws Exception {
        HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
                HttpResponse.BodyHandlers.discarding());
    }
}
