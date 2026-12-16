package com.club;

import com.club.combat.HitboxState;
import com.club.config.ClubConfig;
import com.club.hud.HealthLabel;
import com.club.modules.animations.AnimationType;
import com.club.modules.animations.Pose;
import com.club.modules.hands.HandsModule;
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
    @Test void bothHandsStayIndependent() {
        var c = new ClubConfig();
        var left = c.hands.leftHand;
        var right = c.hands.rightHand;
        left.offsetX = .2f; left.offsetY = .1f; left.offsetZ = -.05f; left.scale = .8f;
        Runnable undo = HandsModule.copySide(left, right);
        assertEquals(left.scale,right.scale); assertEquals(left.offsetZ,right.offsetZ);
        assertEquals(-HandsModule.horizontal(left.offsetX,false),HandsModule.horizontal(right.offsetX,true));
        right.offsetY = .3f; assertEquals(.1f,left.offsetY);
        undo.run(); assertEquals(1f,right.scale); assertEquals(0f,right.offsetX);
    }
    @Test void widthIsPlayerOnly() {
        float old = HitboxState.lineWidth;
        try {
            HitboxState.lineWidth = 4;
            assertEquals(1,HitboxState.ringsFor(false)); assertEquals(1f,HitboxState.widthFor(false));
            assertEquals(7,HitboxState.ringsFor(true)); assertEquals(4f,HitboxState.widthFor(true));
        } finally { HitboxState.lineWidth=old; }
    }
    @Test void everySwingIsContinuousAndMirrored() {
        for (var type : AnimationType.values()) {
            if (type == AnimationType.VANILLA) continue;
            Pose a = new Pose(), b = new Pose();
            assertTrue(type.sample(a,0,1,1).isIdentity());
            assertFalse(type.sample(a,.4f,1,1).isIdentity());
            type.sample(a,0,1,1);
            for (int i=1;i<=1000;i++) {
                float rx=a.rx,ry=a.ry,rz=a.rz;
                type.sample(a,i/1000f,1.5f,1); type.sample(b,i/1000f,1.5f,-1);
                assertEquals(a.tx,-b.tx,1e-6); assertEquals(a.ty,b.ty,1e-6); assertEquals(a.tz,b.tz,1e-6);
                assertEquals(a.rx,b.rx,1e-6); assertEquals(a.ry,-b.ry,1e-6); assertEquals(a.rz,-b.rz,1e-6);
                assertTrue(Math.abs(rx-a.rx)<1 && Math.abs(ry-a.ry)<1 && Math.abs(rz-a.rz)<1);
            }
            assertTrue(a.isIdentity());
        }
    }
}
