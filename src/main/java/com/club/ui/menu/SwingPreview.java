package com.club.ui.menu;

import com.club.compat.Img;
import com.club.compat.Mtx;
import com.club.compat.Tex;
import com.club.modules.animations.AnimationType;
import com.club.modules.animations.Pose;
import com.club.modules.animations.VanillaSwing;
import com.club.ui.Ui;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.club.ui.menu.ClubMenuScreen.*;
import static com.club.ui.text.Weight.REGULAR;

/** A small textured model, isolated from the player, world render, and input. */
final class SwingPreview {
    private static final int WIDTH = 320, HEIGHT = 200, RADIUS = 10;
    private static final Identifier SCENE = Identifier.of("club", "ui/swing-snow.png");
    private static final Identifier SWORD = Identifier.ofVanilla("textures/item/iron_sword.png");
    private static final Identifier SKIN = Identifier.ofVanilla("textures/entity/player/wide/steve.png");
    private final Identifier frame;

    private final Pose pose = new Pose();
    private final Matrix4f itemTransform = new Matrix4f();
    private final Matrix4f armTransform = new Matrix4f();
    private final Vector3f wrist = new Vector3f(), along = new Vector3f();
    private final Vector3f side = new Vector3f(), up = new Vector3f();
    private final Vector3f[] projected = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private final Vector3f edge = new Vector3f(), normal = new Vector3f();

    private NativeImageBackedTexture texture;
    private int[] scene, pixels;
    private float[] depth;
    private List<Face> sword, arm;
    private boolean unavailable;
    private Sample previous;
    private float projectX;

    record Sample(AnimationType type, float phase, float amplitude, boolean left,
                  float scale, float x, float y, float z, boolean emptyHand) {
        static Sample swing(AnimationType type, float phase, float amplitude, boolean left) {
            var h = com.club.config.ClubConfig.get().hands;
            var side = left ? h.leftHand : h.rightHand;
            return h.enabled ? new Sample(type, phase, amplitude, left, side.scale, side.offsetX, side.offsetY, side.offsetZ, false)
                    : new Sample(type, phase, amplitude, left, 1, 0, 0, 0, false);
        }
    }

    SwingPreview(String textureName) { frame = Identifier.of("club", "ui/" + textureName); }

    void paint(DrawContext context, Box box, Sample sample) {
        if (texture == null && !unavailable) load();
        if (texture == null) {
            Ui.renderer().roundedRect(box.x(), box.y(), box.w(), box.h(), 5, FIELD);
            center("Preview unavailable", box.cx(), box.cy(), REGULAR, 11, MUTED);
            return;
        }
        float aspect = com.club.modules.screenstretch.ScreenStretchModule.projectionScaleX()
                * (WIDTH * box.h()) / (HEIGHT * Math.max(1, box.w()));
        if (!sample.equals(previous) || Math.abs(projectX - aspect) > .0001f) {
            projectX = aspect;
            renderPose(sample);
            previous = sample;
        }

        Ui.endFrame();
        Mtx.push(context);
        try {
            Mtx.translate(context, box.x(), box.y());
            int width = Math.round(box.w()), height = Math.round(box.h());
            //? if <1.21.5 {
            context.drawTexture(frame, 0, 0, width, height, 0f, 0f, WIDTH, HEIGHT, WIDTH, HEIGHT);
            //?} else {
            /*context.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, frame,
                    0, 0, 0f, 0f, width, height, WIDTH, HEIGHT, WIDTH, HEIGHT);*/
            //?}
        } finally {
            Mtx.pop(context);
        }
    }

    private void load() {
        var client = MinecraftClient.getInstance();
        try (NativeImage background = image(client, SCENE); NativeImage blade = image(client, SWORD);
             NativeImage skin = image(client, SKIN)) {
            scene = new int[WIDTH * HEIGHT];
            pixels = new int[scene.length];
            depth = new float[scene.length];
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    if (cornerDistance(x, y) > RADIUS) continue;
                    int color = sample(background, x, y, WIDTH, HEIGHT);
                    float light = .55f + .27f * y / HEIGHT;
                    scene[y * WIDTH + x] = lit(color, light, .11f);
                }
            }
            sword = bladeMesh(blade);
            arm = armMesh(skin);
            texture = Tex.linear(() -> "club/swing-preview", new NativeImage(WIDTH, HEIGHT, false));
            client.getTextureManager().registerTexture(frame, texture);
        } catch (IOException e) {
            unavailable = true;
        }
    }

    private static NativeImage image(MinecraftClient client, Identifier path) throws IOException {
        try (var in = client.getResourceManager().open(path)) {
            return NativeImage.read(in);
        }
    }

    private void renderPose(Sample sample) {
        System.arraycopy(scene, 0, pixels, 0, scene.length);
        Arrays.fill(depth, -Float.MAX_VALUE);
        float progress = sample.phase(), amplitude = sample.amplitude(), size = sample.scale();
        boolean mirror = sample.left();
        float offsetX = sample.x() * .59f;
        float offsetY = sample.y() * .59f, offsetZ = sample.z() * .66f;
        AnimationType type = sample.type();
        itemTransform.identity();
        itemTransform.translation(.33f + offsetX, -.247f + offsetY, offsetZ);
        if (type == AnimationType.VANILLA) {
            VanillaSwing.sample(pose, progress, amplitude, 1);
            itemTransform.translate(pose.tx, pose.ty, pose.tz)
                    .rotateY(radians(pose.ry)).rotateZ(radians(pose.rz)).rotateX(radians(pose.rx)).rotateY(radians(-45));
        } else {
            type.sample(pose, progress, amplitude, 1);
            itemTransform.translate(pose.tx, pose.ty, pose.tz)
                    .rotateZ(radians(pose.rz)).rotateY(radians(pose.ry)).rotateX(radians(pose.rx));
        }
        itemTransform.rotateZ(radians(32)).rotateY(radians(-19)).rotateX(radians(-23)).scale(size);

        wrist.set(.341f + pose.tx + offsetX, -.269f + pose.ty + offsetY, .059f + pose.tz + offsetZ);
        along.set(.76f, -.47f, .25f).sub(wrist);
        side.set(-along.y, along.x, 0).normalize(.165f * size);
        side.cross(along, up).normalize(.165f * size);
        armTransform.set(side.x, side.y, side.z, 0, along.x, along.y, along.z, 0,
                up.x, up.y, up.z, 0, wrist.x, wrist.y, wrist.z, 1);
        drawMesh(arm, armTransform, mirror);
        if (!sample.emptyHand()) drawMesh(sword, itemTransform, mirror);
        var image = texture.getImage();
        for (int y = 0; y < HEIGHT; y++)
            for (int x = 0; x < WIDTH; x++)
                Img.setAbgr(image, x, y, pixels[y * WIDTH + x]);
        texture.upload();
    }

    private void drawMesh(List<Face> mesh, Matrix4f transform, boolean mirror) {
        for (Face face : mesh) {
            transform.transformPosition(face.a, projected[0]);
            transform.transformPosition(face.b, projected[1]);
            transform.transformPosition(face.c, projected[2]);
            transform.transformPosition(face.d, projected[3]);
            projected[1].sub(projected[0], edge);
            projected[2].sub(projected[0], normal);
            edge.cross(normal, normal).normalize();
            if (normal.z < -.15f) continue;
            int color = lit(face.color, .72f + .28f * Math.max(0, -.38f * normal.x + .55f * normal.y + .68f * normal.z),
                    .18f * Math.max(0, -.66f * normal.x + .28f * normal.y + .69f * normal.z));
            for (Vector3f point : projected) {
                float unit = HEIGHT * 2.45f / (2.45f - point.z);
                point.x = WIDTH * .5f + point.x * unit * projectX * (mirror ? -1 : 1);
                point.y = HEIGHT * .5f - point.y * unit;
            }
            triangle(projected[0], projected[1], projected[2], color);
            triangle(projected[0], projected[2], projected[3], color);
        }
    }

    private void triangle(Vector3f a, Vector3f b, Vector3f c, int color) {
        float area = edge(a, b, c.x, c.y);
        if (Math.abs(area) < .001f) return;
        int x0 = Math.max(0, (int) Math.floor(Math.min(a.x, Math.min(b.x, c.x))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(a.y, Math.min(b.y, c.y))));
        int x1 = Math.min(WIDTH, (int) Math.ceil(Math.max(a.x, Math.max(b.x, c.x))));
        int y1 = Math.min(HEIGHT, (int) Math.ceil(Math.max(a.y, Math.max(b.y, c.y))));
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                float u = edge(b, c, x + .5f, y + .5f) / area;
                float v = edge(c, a, x + .5f, y + .5f) / area;
                float w = 1 - u - v;
                if (u < -.001f || v < -.001f || w < -.001f) continue;
                int idx = y * WIDTH + x;
                float z = u * a.z + v * b.z + w * c.z;
                if (scene[idx] == 0 || z <= depth[idx]) continue;
                pixels[idx] = color;
                depth[idx] = z;
            }
        }
    }

    private static float edge(Vector3f a, Vector3f b, float x, float y) {
        return (b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x);
    }

    private static float cornerDistance(int x, int y) {
        float dx = Math.max(0, RADIUS - Math.min(x + .5f, WIDTH - x - .5f));
        float dy = Math.max(0, RADIUS - Math.min(y + .5f, HEIGHT - y - .5f));
        return (float) Math.hypot(dx, dy);
    }

    private static int sample(NativeImage img, int x, int y, int w, int h) {
        return Img.abgr(img, (2 * x + 1) * img.getWidth() / (2 * w), (2 * y + 1) * img.getHeight() / (2 * h));
    }

    private static int lit(int color, float light, float tint) {
        return 0xFF000000 | shade(color >> 16, light, 164, tint) << 16
                | shade(color >> 8, light, 133, tint) << 8 | shade(color, light, 220, tint);
    }

    private static int shade(int channel, float light, int pink, float tint) {
        return Math.round((channel & 255) * light * (1 - tint) + pink * tint);
    }

    private static List<Face> bladeMesh(NativeImage blade) {
        var mesh = new ArrayList<Face>();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int color = swordTexel(blade, x, y);
                if (color == 0) continue;
                Vector3f[] near = swordQuad(x, y, .027f), far = swordQuad(x, y, -.027f);
                mesh.add(new Face(near[0], near[1], near[2], near[3], color));
                mesh.add(new Face(far[3], far[2], far[1], far[0], color));
                int[] dx = {-1, 0, 1, 0}, dy = {0, 1, 0, -1};
                for (int i = 0; i < 4; i++) {
                    if (swordTexel(blade, x + dx[i], y + dy[i]) != 0) continue;
                    int j = (i + 1) % 4;
                    mesh.add(new Face(near[j], near[i], far[i], far[j], lit(color, .76f, 0)));
                }
            }
        }
        return mesh;
    }

    private static int swordTexel(NativeImage blade, int x, int y) {
        if (x < 0 || y < 0 || x >= 16 || y >= 16) return 0;
        int color = sample(blade, x, y, 16, 16);
        return (color >>> 24) < 128 ? 0 : color;
    }

    private static Vector3f[] swordQuad(int x, int y, float z) {
        float l = (x - 3.65f) * .045f, t = (12.25f - y) * .045f;
        float r = l + .045f, b = t - .045f;
        return new Vector3f[]{new Vector3f(l, t, z).rotateZ(radians(45)), new Vector3f(l, b, z).rotateZ(radians(45)),
                new Vector3f(r, b, z).rotateZ(radians(45)), new Vector3f(r, t, z).rotateZ(radians(45))};
    }

    private static List<Face> armMesh(NativeImage skin) {
        var mesh = new ArrayList<Face>();
        var frontTopLeft = new Vector3f(-.5f, 1, .5f);
        var frontTopRight = new Vector3f(.5f, 1, .5f);
        var backTopLeft = new Vector3f(-.5f, 1, -.5f);
        var backTopRight = new Vector3f(.5f, 1, -.5f);
        var frontLeft = new Vector3f(-.5f, 0, .5f);
        var frontRight = new Vector3f(.5f, 0, .5f);
        var backLeft = new Vector3f(-.5f, 0, -.5f);
        var backRight = new Vector3f(.5f, 0, -.5f);
        skinFace(mesh, skin, 44, 20, 12, frontTopLeft, frontTopRight, frontLeft);
        skinFace(mesh, skin, 52, 20, 12, backTopRight, backTopLeft, backRight);
        skinFace(mesh, skin, 40, 20, 12, backTopLeft, frontTopLeft, backLeft);
        skinFace(mesh, skin, 48, 20, 12, frontTopRight, backTopRight, frontRight);
        skinFace(mesh, skin, 48, 16, 4, frontLeft, frontRight, backLeft);
        skinFace(mesh, skin, 44, 16, 4, backTopLeft, backTopRight, frontTopLeft);
        return mesh;
    }

    private static void skinFace(List<Face> mesh, NativeImage skin, int u, int v, int height,
                                 Vector3f topLeft, Vector3f topRight, Vector3f bottomLeft) {
        var across = new Vector3f(topRight).sub(topLeft).div(4);
        var down = new Vector3f(bottomLeft).sub(topLeft).div(height);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < 4; x++) {
                var a = new Vector3f(topLeft).fma(x, across).fma(y, down);
                var b = new Vector3f(a).add(down);
                mesh.add(new Face(a, b, new Vector3f(b).add(across), new Vector3f(a).add(across),
                        sample(skin, u + x, v + y, 64, 64)));
            }
        }
    }

    private static float radians(float degrees) { return degrees * (float) (Math.PI / 180); }

    void close() {
        if (texture != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(frame);
        texture = null;
        pixels = scene = null;
        depth = null;
        sword = arm = null;
        unavailable = false;
        previous = null;
    }

    private record Face(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {}
}
