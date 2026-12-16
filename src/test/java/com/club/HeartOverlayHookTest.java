package com.club;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.junit.jupiter.api.Assertions.*;

final class HeartOverlayHookTest {
    private static MethodNode method(String owner, String name) throws Exception {
        try (var stream = HeartOverlayHookTest.class.getResourceAsStream("/" + owner + ".class")) {
            assertNotNull(stream, owner);
            ClassNode type = new ClassNode();
            new ClassReader(stream).accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return type.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
        }
    }

    @Test void containerCoordinatesStayInTheCapturedSlots() throws Exception {
        String hud = "net/minecraft/client/gui/hud/InGameHud";
        var hook = method("com/club/mixin/MixinInGameHud", "club$heartIcon");
        // Using ModifyArgs here crashes in production even when the mod's overlay is disabled.
        assertEquals("(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;II)V", hook.desc);
        for (AbstractInsnNode op : method(hud, "renderHealthBar").instructions) {
            if (!(op instanceof MethodInsnNode call) || !call.owner.equals(hud) || !call.name.equals("drawHeart")) continue;
            // Stack ends with x, y, hardcore, blinking, half.
            var y = call.getPrevious().getPrevious().getPrevious().getPrevious();
            var x = y.getPrevious();
            assertEquals(Opcodes.ILOAD, x.getOpcode());
            assertEquals(Opcodes.ILOAD, y.getOpcode());
            assertEquals(20, ((VarInsnNode) x).var);
            assertEquals(21, ((VarInsnNode) y).var);
            return;
        }
        fail("Missing vanilla heart container draw");
    }
}
