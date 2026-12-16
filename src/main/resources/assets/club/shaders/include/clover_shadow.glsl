// Both shape pipelines supply sdRoundBox and a 5.5-unit corner radius.
// The accent follows the panel as it moves. Only its perimeter needs the full falloff.
vec4 cloverShadow(vec2 p, vec2 halfExtent, float r, float d, vec3 accent) {
    float unit = max(r / 5.5, 0.01);
    float edge = d / unit;
    vec3 ink = vec3(14.0, 8.0, 19.0) / 255.0;
    const float opacity = 130.0 / 255.0;
    if (edge <= -2.35) return vec4(ink, opacity);
    if (edge >= 7.3) return vec4(0.0);

    // A brighter upper left, a softer lower right and a faint reflection on the left.
    vec2 uv = clamp(p / halfExtent, -1.0, 1.0);
    vec2 a = (uv - vec2(-0.67, -0.98)) / vec2(0.82, 1.08);
    vec2 b = (uv - vec2( 0.71,  0.98)) / vec2(0.68, 0.87);
    vec2 c = (uv - vec2(-1.00,  0.28)) / vec2(0.40, 0.65);
    float light = min(1.0, exp2(-2.0 * dot(a, a)) + 0.68 * exp2(-2.0 * dot(b, b))
                           + 0.33 * exp2(-2.0 * dot(c, c)));

    float drop = sdRoundBox(p - vec2(0.22, 0.53) * unit, halfExtent, r) / unit + 0.45;
    float contact = 1.0 - smoothstep(0.0, 3.45, drop);
    float extent = 3.55 + 3.274 * light + 0.45 * uv.y;
    float aura = 1.0 - smoothstep(-0.55, extent, edge);
    float band = smoothstep(-2.35, 0.90, edge);
    float pigment = (0.25 + 0.75 * light) * band;
    vec3 plum = mix(vec3(0.28, 0.073, 0.177), accent, 0.5004);
    float coverage = opacity * contact + 0.5224 * aura * (1.0 - contact) * (0.31 + 0.69 * light)
                     + band * 0.159 * light * contact;
    return vec4(mix(ink, plum, pigment * 0.9038), coverage);
}
