// The shape vertex stream carries the sampling step in its unused border-width field.
uniform sampler2D Sampler0;
in vec2 localPos;
in vec4 vertexColor;
in vec2 halfSize;
in float radius;
in float thickness;
out vec4 fragColor;

vec3 tap(vec2 p, vec2 extent) {
    return texture(Sampler0, clamp(p, vec2(0.5), extent - 0.5) / extent).rgb;
}

void main() {
    float r = min(radius, min(halfSize.x, halfSize.y));
    vec2 d = abs(localPos) - halfSize + r;
    float sd = min(max(d.x, d.y), 0.0) + length(max(d, 0.0)) - r;
    float coverage = clamp(0.5 - sd / max(fwidth(sd), 0.0001), 0.0, 1.0);
    if (coverage <= 0.0) discard;

    vec2 extent = vec2(textureSize(Sampler0, 0));
    vec2 p = gl_FragCoord.xy;
    float s = thickness * clamp(extent.y / 540.0, 0.8, 4.0);
    // Rotate the kernel off the pixel grid to soften horizontal and vertical block edges equally.
    vec2 dx = s * vec2(0.92388, 0.38268);
    vec2 dy = vec2(-dx.y, dx.x);
    vec3 rgb = 0.12 * tap(p, extent);
    rgb += 0.10 * (tap(p + dx, extent) + tap(p - dx, extent)
                 + tap(p + dy, extent) + tap(p - dy, extent));
    rgb += 0.075 * (tap(p + dx + dy, extent) + tap(p - dx - dy, extent)
                 + tap(p + dx - dy, extent) + tap(p - dx + dy, extent));
    rgb += 0.045 * (tap(p + 2.0 * dx, extent) + tap(p - 2.0 * dx, extent)
                 + tap(p + 2.0 * dy, extent) + tap(p - 2.0 * dy, extent));
    // Compress highlights in the sampled world only. Keep white labels readable over snow and sky.
    float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    rgb = mix(rgb, vec3(luma), 0.14);
    rgb *= 1.0 - 0.27 * smoothstep(0.38, 1.0, luma);
    rgb += vec3(0.040, 0.044, 0.065) * (1.0 - smoothstep(0.0, 0.36, luma));
    fragColor = vec4(rgb, coverage * vertexColor.a) * ColorModulator;
}
