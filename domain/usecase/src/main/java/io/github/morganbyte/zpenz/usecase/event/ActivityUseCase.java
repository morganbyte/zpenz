package io.github.morganbyte.zpenz.usecase.event;

import io.github.morganbyte.zpenz.model.event.LedgerEvent;
import io.github.morganbyte.zpenz.model.event.gateways.ActivityRepository;
import io.github.morganbyte.zpenz.model.ledger.OwnerId;

import java.util.List;
import java.util.Objects;

/** La actividad de cada persona, armada con los eventos recibidos (ADR-0011). */
public class ActivityUseCase {

    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_LIMIT = 200;

    private final ActivityRepository activity;

    public ActivityUseCase(ActivityRepository activity) {
        this.activity = Objects.requireNonNull(activity);
    }

    /** Un evento repetido se ignora. */
    public void record(LedgerEvent event) {
        activity.record(event);
    }

    /** @throws IllegalArgumentException si el límite está fuera de 1 a {@value #MAX_LIMIT} */
    public List<LedgerEvent> latest(OwnerId owner, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("El límite debe estar entre 1 y " + MAX_LIMIT + ": " + limit);
        }
        return activity.latest(owner, limit);
    }
}
