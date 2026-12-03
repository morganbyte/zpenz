package io.github.morganbyte.zpenz.model.event.gateways;

/** Puerto que avisa que hay eventos confirmados por enviar. No espera a que se envíen. */
public interface EventSignal {

    void eventsAdded();
}
