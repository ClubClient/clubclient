#version 150
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
in vec2 texCoord0;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec4 outc = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    if (outc.a <= 0.0) discard;
    fragColor = outc;
}
