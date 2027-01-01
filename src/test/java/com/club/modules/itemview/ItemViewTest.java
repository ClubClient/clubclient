package com.club.modules.itemview;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ItemViewTest {
    @Test void allPathsAreDistinctAndRecoverAtAnyTempoAndTravel() {
        var unique=new java.util.HashSet<Strike.Pose>();
        var m=new ItemView.Motion();
        for (var strike : Strike.values()) {
            m.style=strike.name();
            assertTrue(unique.add(strike.sample(.44f,1)));
            for(float travel:new float[]{.45f,1,1.25f}) for(float tempo:new float[]{.55f,1,1.75f}) {
                m.tempo=tempo; m.amplitude=travel;
                var prev=m.at(0);
                assertEquals(Strike.Pose.REST,prev);
                for (int i=1;i<=600;i++) {
                    var p=m.at(i/600f);
                    assertTrue(Math.abs(Math.IEEEremainder(p.angle()-prev.angle(),360))<10, strike.name());
                    assertEquals(0f,p.inward());
                    assertEquals(0f,p.down());
                    assertEquals(1f,p.size());
                    prev=p;
                }
                assertEquals(Strike.Pose.REST,prev);
            }
        }
        assertEquals(8,unique.size());
        m.enabled=false;
        assertEquals(Strike.Pose.REST,m.at(.42f));
    }

    @Test void mirroredFlightAndGripUseTheSameProjectionAtAnyGuiScale() {
        var a=new ItemView.Side();
        for(float aspect:new float[]{4f/3,16f/9,16f/10,1}) for(var path:Strike.values()) {
            float stretch=1.6f/aspect;
            for(int i=0;i<101;i++) {
                var pose=path.sample(i/100f,1);
                var r=ItemView.place(a,true,true,false,960,600,stretch,pose);
                var l=ItemView.place(a,false,true,false,960,600,stretch,pose);
                var big=ItemView.place(a,true,true,false,1920,1200,stretch,pose);
                assertEquals(960,r.x()+l.x(),.001);
                assertEquals(r.y(),l.y(),.001);
                assertEquals(2*r.x(),big.x(),.001);
                assertEquals(2*r.y(),big.y(),.001);
                assertEquals(2*r.side(),big.side(),.001);
                assertEquals(-Math.PI/2,r.radians()+l.radians(),.00001);
                assertTrue(r.y()>0 && r.y()<600);
                assertTrue(r.x()>0 && r.x()<960);
                {
                    assertEquals(960*.796f,r.x(),.01);
                    assertEquals(600*.805f,r.y(),.01);
                }
            }
        }
    }

    @Test void sideCopyIsIndependentAndMalformedSettingsRecover() {
        ItemView v=new ItemView();v.left.x=.09f;v.left.tilt=35;
        v.right.copy(v.left);v.left.copy(new ItemView.Side());
        assertEquals(.09f,v.right.x);assertEquals(35,v.right.tilt);
        v.left=null;v.right.y=Float.NaN;v.right.scale=7;
        v.sanitize();assertNotNull(v.left);assertEquals(0,v.right.y);assertEquals(1.7f,v.right.scale);
        var m=new ItemView.Motion();m.style="VAULT";m.tempo=Float.NaN;m.sanitize();
        assertEquals("ARC",m.style);assertEquals(1,m.tempo);
    }

    @Test void noAngleDependentCorrectionAtTheEdgeEvenAtMaxSize() {
        var a=new ItemView.Side();
        a.scale=1.7f; a.tilt=42; a.x=.12f; a.y=-.12f;
        for(boolean right:new boolean[]{true,false}) for(boolean tool:new boolean[]{true,false}) {
            var rest=ItemView.place(a,right,tool,false,960,600,1.2f,Strike.Pose.REST);
            for(Strike path:Strike.values())for(int i=1;i<=200;i++){
                var hit=ItemView.place(a,right,tool,false,960,600,1.2f,path.sample(i/200f,1.25f));
                assertEquals(rest.x(),hit.x());assertEquals(rest.y(),hit.y());
                assertEquals(rest.side(),hit.side());assertEquals(rest.gripX(),hit.gripX());
                assertEquals(rest.gripY(),hit.gripY());
            }
        }
    }
    @Test void repeatedClicksAndZeroVanillaProgressCannotRewindOrDuplicateTheStroke() {
        var clock=new SwingClock();
        var item=new Object();
        assertEquals(0,clock.phase(item,.12f,100,400));
        assertEquals(.25f,clock.phase(item,.80f,200,400));
        assertEquals(.5f,clock.phase(item,.12f,300,400));
        assertEquals(.75f,clock.phase(item,0,400,400));
        assertEquals(.875f,clock.phase(item,.15f,450,400));
        assertEquals(0f,clock.phase(item,.33f,501,400));
        assertEquals(0f,clock.phase(item,.5f,550,400));
        assertEquals(0f,clock.phase(item,.05f,600,400));
        assertEquals(.25f,clock.phase(item,.5f,700,400));
        assertEquals(0f,clock.phase(new Object(),.7f,710,400));
    }
    @Test void tempoOnlyChangesDuration() {
        var m=new ItemView.Motion();
        var pose=m.at(.4f);
        long duration=m.durationNanos();
        m.tempo=1.5f;
        assertTrue(m.durationNanos()<duration);
        assertEquals(pose,m.at(.4f));
    }
}
