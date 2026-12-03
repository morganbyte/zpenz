package io.github.morganbyte.zpenz.model.event;

/** Los eventos del libro (ADR-0011). Una transferencia produce {@link #ENTRY_POSTED}. */
public enum EventType {
    ACCOUNT_CREATED("account.created"),
    ENTRY_POSTED("entry.posted"),
    ENTRY_REVERSED("entry.reversed");

    private final String key;

    EventType(String key) {
        this.key = key;
    }

    /** El nombre con el que viaja el evento. */
    public String key() {
        return key;
    }

    /** @throws IllegalArgumentException si no hay un evento con ese nombre */
    public static EventType ofKey(String key) {
        for (EventType type : values()) {
            if (type.key.equals(key)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Evento desconocido: " + key);
    }
}
