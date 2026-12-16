package com.club.ui.menu;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.Window;

import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.GLFW_KEY_UNKNOWN;

/** Forward movement key edges while the menu is being used with the mouse. */
final class MenuMovement {
    private final Map<String, InputUtil.Key> keyCache = new HashMap<>();
    private final KeyBinding[] keys;
    private final boolean[] pressed;

    MenuMovement(MinecraftClient client) {
        var options = client.options;
        keys = new KeyBinding[]{options.forwardKey, options.backKey, options.leftKey, options.rightKey,
                options.jumpKey, options.sneakKey, options.sprintKey};
        pressed = new boolean[keys.length];
    }

    void update(Window window, boolean allowMovement) {
        for (int i = 0; i < keys.length; i++) {
            boolean down = allowMovement && isDown(window, keys[i]);
            if (down == pressed[i]) continue;
            keys[i].setPressed(down);
            pressed[i] = down;
        }
    }

    private boolean isDown(Window window, KeyBinding binding) {
        InputUtil.Key key = keyCache.computeIfAbsent(binding.getBoundKeyTranslationKey(), InputUtil::fromTranslationKey);
        if (key.getCategory() != InputUtil.Type.KEYSYM || key.getCode() == GLFW_KEY_UNKNOWN) return false;
        //? if <1.21.9 {
        return InputUtil.isKeyPressed(window.getHandle(), key.getCode());
        //?} else {
        /*return InputUtil.isKeyPressed(window, key.getCode());*/
        //?}
    }
}
