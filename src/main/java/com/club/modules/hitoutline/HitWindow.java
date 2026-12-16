package com.club.modules.hitoutline;

import java.util.HashMap;
import java.util.UUID;

/** Independent timers, keyed by player and invalidated on respawn. */
final class HitWindow {
    private static final long DURATION_NANOS = 10_000_000_000L;
    private record Entry(int entityId, long started) {
        boolean expired(long now) { return now - started >= DURATION_NANOS; }
    }
    private final HashMap<UUID, Entry> players = new HashMap<>();

    void hit(UUID id, int entityId, long now) { players.put(id, new Entry(entityId, now)); }

    boolean active(UUID id, int entityId, long now) {
        Entry entry = players.get(id);
        return entry != null && entityId == entry.entityId && !entry.expired(now);
    }

    void expire(long now) { players.values().removeIf(e -> e.expired(now)); }
    void forget(UUID id) { players.remove(id); }
    boolean isEmpty() { return players.isEmpty(); }
    void clear() { players.clear(); }
}
