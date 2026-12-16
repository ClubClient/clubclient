package com.club.modules.hitoutline;

import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.RenderLayer;

/** Draw an outline with the same depth offset as this feature's visible geometry. */
public interface HitLayer {
    void club$drawLayered(RenderLayer outline, BuiltBuffer buffer);
}
