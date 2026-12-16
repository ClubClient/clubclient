package com.club.modules.zoom;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ZoomWheelTest {
    @Test void fractionalInputAccumulatesAndDirectionChangesCancel() {
        var wheel = new ZoomModule.Wheel();
        for (int n = 0; n < 9; n++) assertEquals(0, wheel.take(.1));
        assertEquals(1, wheel.take(.1));
        assertEquals(0, wheel.take(-.75));
        assertEquals(0, wheel.take(.75));
        assertEquals(-3, wheel.take(-3.25));
        assertEquals(-1, wheel.take(-.75));
    }

    @Test void aNewZoomSessionStartsWithAnEmptyWheel() {
        var wheel = new ZoomModule.Wheel();
        assertEquals(0, wheel.take(.6));
        wheel.reset();
        assertEquals(0, wheel.take(Double.NaN));
        assertEquals(0, wheel.take(.6));
        assertEquals(1, wheel.take(.4));
    }
}
