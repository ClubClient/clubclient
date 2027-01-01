package com.club.ui.menu;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StarPathTest {
    @Test void visitsExistingStarsInOrder() {
        int[][] coords={{255,51},{291,29},{326,36},{335,59},{404,22},{436,27},{452,16},{481,51}};
        for(int i=0;i<coords.length;i++){
            float p=StarPath.stop(i);
            assertEquals(coords[i][0],StarPath.x(StarPath.section(p),p),.001f);
            assertEquals(coords[i][1],StarPath.y(StarPath.section(p),p),.001f);
        }
    }

    @Test void neverJumpsBackOrLeavesArt() {
        float previous=0;
        for(int i=0;i<=7200;i++){
            float t=i/1000f;
            float p=StarPath.position(t);
            assertTrue(p>=previous && p<=StarPath.stop(StarPath.LAST));
            assertTrue(StarPath.fade(t)>=0 && StarPath.fade(t)<=1);
            assertTrue(StarPath.tail(t)>=0 && StarPath.tail(t)<=42);
            previous=p;
        }
    }

    @Test void pausesWithNoFlashOrTrail() {
        assertEquals(0f,StarPath.fade(0));
        assertEquals(1f,StarPath.fade(2));
        assertEquals(0f,StarPath.fade(5.15f));
        assertEquals(0f,StarPath.tail(5.15f));
        assertEquals(StarPath.stop(StarPath.LAST),StarPath.position(7.2f),.001f);
    }
}
