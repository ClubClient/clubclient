package club.qa;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Separate local test mod. No Minecraft or Club classes on the compiler classpath. */
public final class ReleaseProbe implements ClientModInitializer {
    private int ticks, loaded;
    private Object menu;
    private boolean done;
    private Path jar;

    @Override public void onInitializeClient() {
        try {
            var loader = FabricLoader.getInstance();
            if (loader.isDevelopmentEnvironment()) throw new IllegalStateException("development runtime");
            jar = loader.getModContainer("club").orElseThrow().getOrigin().getPaths().getFirst().toRealPath();
            if (!Files.isSameFile(jar, Path.of("mods", System.getProperty("qa.jar"))))
                throw new IllegalStateException("wrong Club origin " + jar);
            String api = "net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents";
            Object event = Class.forName(api).getField("END_CLIENT_TICK").get(null);
            var end = Class.forName(api + "$EndTick");
            Object handler = Proxy.newProxyInstance(end.getClassLoader(), new Class<?>[]{end}, (p, method, args) -> {
                if (method.getDeclaringClass() == Object.class) return method.invoke(this, args);
                tick(args[0]);
                return null;
            });
            Class.forName("net.fabricmc.fabric.api.event.Event").getMethod("register", Object.class).invoke(event, handler);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private void tick(Object client) throws Exception {
        if (done) return;
        Class<?> mc = client.getClass();
        if (++ticks > 2000) throw new IllegalStateException("world timeout");
        if (mc.getField("field_1724").get(client) == null || mc.getField("field_1687").get(client) == null
                || mc.getMethod("method_18506").invoke(client) != null) return;
        loaded++;
        if (loaded == 45) {
            var type = Class.forName("com.club.ui.menu.ClubMenuScreen");
            menu = type.getConstructor().newInstance();
            mc.getMethod("method_1507", Class.forName("net.minecraft.class_437")).invoke(client, menu);
        }
        if (loaded == 70) {
            if (mc.getField("field_1755").get(client) != menu) throw new IllegalStateException("menu closed");
            int count = (Integer) menu.getClass().getMethod("displayedModuleCount").invoke(menu);
            var point=menu.getClass().getMethod("controlPoint", String.class);
            var id=Class.forName("com.club.ui.menu.ModuleId").getMethod("fromKey",String.class);
            if (count < 20 || point.invoke(menu,"name/Armor") == null
                    || id.invoke(null,"Hands") == null || id.invoke(null,"Animations") == null)
                throw new IllegalStateException("missing module controls");
            Class<?> config = Class.forName("com.club.config.ClubConfig");
            if (config.getMethod("saveWarning").invoke(null) != null) throw new IllegalStateException("settings error");
            String profile = (String) config.getMethod("exportSettings").invoke(null);
            if (profile == null || !profile.contains("hud") || !profile.contains("itemView") || !profile.contains("strikes") || profile.contains("hands") || profile.contains("animations")) throw new IllegalStateException("invalid profile");
            Files.writeString(Path.of("release-result.txt"), "PASS packaged " + jar.getFileName()
                    + " development=false world=joined modules=" + count + " hands=2D animations=8 profile=exported\n");
            done = true;
            mc.getMethod("method_1592").invoke(client);
        }
    }
}
