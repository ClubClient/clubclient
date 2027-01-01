package com.club;

import com.club.combat.HitboxState;
import com.club.hud.HealthLabel;
import com.club.modules.saturation.SaturationRender;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ClientPresentationTest {
    @Test void coloredTargetHpMatchesUtilities() {
        assertNull(HealthLabel.of(0,20));
        assertEquals(1, HealthLabel.of(.1f,20).value());
        assertEquals(HealthLabel.RED,HealthLabel.of(5,20).color());
        assertEquals(HealthLabel.YELLOW,HealthLabel.of(10,20).color());
        assertEquals(HealthLabel.GREEN,HealthLabel.of(10.2f,20).color());
    }
    @Test void reserveTracksQuarterIcons() {
        assertEquals(0,SaturationRender.reserveWidth(0,0));
        assertEquals(9,SaturationRender.reserveWidth(3,0));
        assertEquals(5,SaturationRender.reserveWidth(3,1));
        assertEquals(0,SaturationRender.reserveWidth(3,2));
        assertEquals(9,SaturationRender.reserveWidth(20,9));
    }
    @Test void widthIsPlayerOnly() {
        float old = HitboxState.lineWidth;
        try {
            HitboxState.lineWidth = 4;
            assertEquals(1,HitboxState.ringsFor(false)); assertEquals(1f,HitboxState.widthFor(false));
            assertEquals(7,HitboxState.ringsFor(true)); assertEquals(4f,HitboxState.widthFor(true));
        } finally { HitboxState.lineWidth=old; }
    }
}
