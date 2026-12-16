#version 120
uniform sampler2D colortex0;
varying vec2 uv;
void main(){
    vec3 rgb = texture2D(colortex0, uv).rgb;
    gl_FragColor = vec4(pow(max(rgb, vec3(0.0)), vec3(0.98, 1.0, 1.02)), 1.0);
}
