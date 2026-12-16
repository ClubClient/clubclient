package com.club.modules.hitoutline;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class HitWindowTest {
    @Test void tenSecondsPerPlayerAndRefreshOnlyTheOneHit() {
        var h = new HitWindow();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        h.hit(a, 1, 0);
        h.hit(b, 2, 0);
        h.hit(a, 1, 4_000_000_000L);
        assertTrue(h.active(b, 2, 9_999_999_999L));
        assertFalse(h.active(b, 2, 10_000_000_000L));
        h.expire(10_000_000_000L);
        assertTrue(h.active(a, 1, 10_000_000_000L));
        assertFalse(h.active(a, 3, 10_000_000_000L));
        h.expire(14_000_000_000L);
        assertTrue(h.isEmpty());
    }

    @Test void deathOrWorldChangeClearsImmediately() {
        var h = new HitWindow();
        UUID id = UUID.randomUUID();
        h.hit(id, 1, 0);
        h.forget(id);
        assertFalse(h.active(id, 1, 1));
        h.hit(id, 1, 2);
        h.clear();
        assertFalse(h.active(id, 1, 3));
    }
}
