package io.github.morganbyte.zpenz.config;

import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.registry.otlp.OtlpConfig;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

/** Envía a Grafana Cloud solo las métricas elegidas, y solo si hay credenciales (ADR-0013). */
@Configuration
public class MetricsConfig {

    static final Set<String> ALLOWED = Set.of(
            "http.server.requests",
            "jvm.memory.used", "jvm.memory.max", "process.cpu.usage", "process.uptime",
            "hikaricp.connections.active", "hikaricp.connections.pending", "hikaricp.connections.max",
            "zpenz.ledger.operations", "zpenz.events.sent", "zpenz.events.failed");

    @Bean
    MeterFilter onlyChosenMetrics() {
        return MeterFilter.denyUnless(MetricsConfig::isAllowed);
    }

    /** Las visitas de Render a /actuator no son uso de la aplicación. */
    private static boolean isAllowed(Meter.Id id) {
        String uri = id.getTag("uri");
        return ALLOWED.contains(id.getName()) && (uri == null || !uri.startsWith("/actuator"));
    }

    @Bean
    @ConditionalOnExpression("""
            '${zpenz.metrics.url:}' != '' and '${zpenz.metrics.instance-id:}' != '' \
            and '${zpenz.metrics.token:}' != ''""")
    OtlpMeterRegistry otlpMeterRegistry(MetricsProperties properties) {
        return new OtlpMeterRegistry(new GrafanaConfig(properties), Clock.SYSTEM);
    }

    record GrafanaConfig(MetricsProperties properties) implements OtlpConfig {

        @Override
        public String get(String key) {
            return null;
        }

        @Override
        public Duration step() {
            return properties.step();
        }

        @Override
        public String url() {
            return properties.url() + "/v1/metrics";
        }

        @Override
        public Map<String, String> resourceAttributes() {
            return Map.of("service.name", "zpenz");
        }

        @Override
        public Map<String, String> headers() {
            String credentials = properties.instanceId() + ":" + properties.token();
            return Map.of("Authorization", "Basic "
                    + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
        }
    }
}
