package io.github.morganbyte.zpenz.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/** Conexión con Grafana Cloud (ADR-0013). La dirección termina en {@code /otlp}. */
@ConfigurationProperties("zpenz.metrics")
public record MetricsProperties(@DefaultValue("") String url, @DefaultValue("") String instanceId,
                                @DefaultValue("") String token, @DefaultValue("1m") Duration step) {

    /** Sin el token: no debe aparecer en los registros. */
    @Override
    public String toString() {
        return "MetricsProperties[url=" + url + "]";
    }
}
