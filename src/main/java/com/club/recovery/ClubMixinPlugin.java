package com.club.recovery;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Leave vanilla's classes untouched during a Club recovery launch. */
public final class ClubMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) { ClubRecovery.session(); }

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return !ClubRecovery.session().safe();
    }

    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
