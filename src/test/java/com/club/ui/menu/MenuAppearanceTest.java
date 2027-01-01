package com.club.ui.menu;

import com.club.config.ClubConfig;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MenuAppearanceTest {
    @Test void oldSettingsKeepBothTheThemeAndDefaultEffects() {
        var c = new Gson().fromJson("{\"constellation\":true}", ClubConfig.class);
        assertTrue(c.constellation);
        assertTrue(c.showMenuDecorations() && c.animateMenu() && c.blurMenu());
        assertFalse(c.menuLite);
    }

    @Test void liteTemporarilyOverridesEveryCombinationWithoutChangingIt() {
        for(int i=0;i<8;i++) {
            var c=new ClubConfig();
            c.menuDecorations=(i&1)!=0;
            c.menuAnimations=(i&2)!=0;
            c.menuBlur=(i&4)!=0;
            c.menuLite=true;
            assertFalse(c.showMenuDecorations() || c.animateMenu() || c.blurMenu());
            c.menuLite=false;
            assertEquals((i&1)!=0,c.showMenuDecorations());
            assertEquals((i&2)!=0,c.animateMenu());
            assertEquals((i&4)!=0,c.blurMenu());
        }
    }

    @Test void disablingMotionDuringATransitionIsImmediateAndReEnablingDoesNotReplayIt() {
        var motion=new MenuMotion();
        motion.begin(0);
        motion.position("appearance/sky",0);
        motion.position("appearance/sky",1);
        motion.begin(.09f);
        float halfway=motion.position("appearance/sky",1);
        assertTrue(halfway>0 && halfway<1);
        motion.animate(false);
        assertEquals(1,motion.position("appearance/sky",1));
        assertEquals(0,motion.position("appearance/sky",0));
        motion.animate(true);
        assertEquals(0,motion.position("appearance/sky",0));
    }

    @Test void reversingThemeKeepsTheCurrentColorAndCompletesWithin190ms() {
        var m=new MenuMotion();
        m.begin(0);m.position("appearance/sky",0);m.position("appearance/sky",1);
        m.begin(.12f);
        float before=m.position("appearance/sky",1);
        assertEquals(before,m.position("appearance/sky",0));
        m.begin(.311f);
        assertEquals(0,m.position("appearance/sky",0));
    }
}
