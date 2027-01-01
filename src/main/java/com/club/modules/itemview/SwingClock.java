package com.club.modules.itemview;

/** Start on a local swing edge. Only elapsed render time drives the visual angle. */
final class SwingClock {
    private float previous;
    private long start, span;
    private Object owner;
    private boolean running;
    void reset() { running=false; previous=0; owner=null; }

    float phase(Object item,float signal,long now,long duration) {
        boolean edge=signal>0 && (previous<=0 || previous-signal>.04f);
        previous=signal;
        if(owner!=item) {
            owner=item;
            running=false;
        }
        // Never blend into a second pose, rewind an unfinished turn or queue a strike on release.
        if(running && now-start>=span) running=false;
        if(edge && !running) {
            start=now;
            span=duration;
            running=true;
        }
        return running ? Math.clamp((float)(now-start)/span,0f,1f) : 0f;
    }
}
