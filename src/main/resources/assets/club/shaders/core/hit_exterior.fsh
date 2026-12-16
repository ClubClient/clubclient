#version 150

uniform sampler2D Sampler0;
out vec4 fragColor;

// A half-texel offset checks a 2x2 group in the binary, linearly filtered mask.
float tap(vec2 offset, vec2 size) {
    vec2 p = clamp(gl_FragCoord.xy + offset, vec2(0.5), size - 0.5);
    return textureLod(Sampler0, p / size, 0.0).a;
}

float side(vec2 normal, vec2 tangent, vec2 size) {
    vec2 edge = 2.5 * normal;
    vec2 along = 1.5 * tangent;
    return max(tap(edge, size), max(tap(edge - along, size), tap(edge + along, size)));
}

void main() {
    // Minecraft's outline checks four axial neighbors, then filters over a
    // radius of two on each axis. Expand by precisely that footprint (7x7
    // minus the four far corners) to put its inner edge just outside armor.
    vec2 size = vec2(textureSize(Sampler0, 0));
    vec2 x = vec2(1, 0), y = vec2(0, 1);
    float center = max(max(tap(vec2(-0.5, -0.5), size), tap(vec2(0.5, -0.5), size)),
                       max(tap(vec2(-0.5,  0.5), size), tap(vec2(0.5,  0.5), size)));
    float sides = max(max(side(x, y, size), side(-x, y, size)),
                      max(side(y, x, size), side(-y, x, size)));
    if (max(center, sides) < 0.1) discard;

    // Only the mask goes to the entity outline buffer. Vanilla supplies the stroke.
    fragColor = vec4(vec3(254.0 / 255.0), 1.0);
}
