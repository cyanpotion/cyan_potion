#version 330 core

in vec2 uv;
layout(location = 0) out vec4 fragment;
uniform sampler2D atlas;
uniform sampler2D maskTexture;
uniform vec4 maskViewport;
uniform int mode;
uniform float opacity;
uniform vec3 multiplyColor;
uniform vec3 screenColor;

void main() {
    vec4 sampleColor = texture(atlas, uv);
    if (mode == 1) {
        fragment = vec4(sampleColor.a);
        return;
    }
    float coverage = 1.0;
    if (mode >= 2) {
        coverage = texture(maskTexture, (gl_FragCoord.xy - maskViewport.xy) / maskViewport.zw).r;
        if (mode == 3) {
            coverage = 1.0 - coverage;
        }
    }
    vec3 rgb = 1.0 - (1.0 - sampleColor.rgb * multiplyColor) * (1.0 - screenColor);
    float alpha = sampleColor.a * coverage * opacity;
    fragment = vec4(rgb * alpha, alpha);
}
