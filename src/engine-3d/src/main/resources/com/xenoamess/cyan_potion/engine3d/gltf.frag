#version 330 core

in vec3 worldPosition;
in vec3 worldNormal;
in vec4 worldTangent;
in vec2 uv;
in vec4 vertexColor;
layout(location = 0) out vec4 fragment;

uniform sampler2D baseTexture;
uniform sampler2D surfaceTexture;
uniform sampler2D normalTexture;
uniform sampler2D aoTexture;
uniform sampler2D emissiveTexture;
uniform vec4 baseFactor;
uniform vec3 emissiveFactor;
uniform vec4 surface;
uniform vec4 specular;
uniform int alphaMode;
uniform float alphaCutoff;
uniform bool unlit;
uniform vec3 camera;

const float PI = 3.14159265359;

vec3 encodeSrgb(vec3 linearColor) {
    linearColor = max(vec3(0.0), linearColor);
    return mix(1.055 * pow(linearColor, vec3(1.0 / 2.4)) - 0.055, linearColor * 12.92,
               lessThanEqual(linearColor, vec3(0.0031308)));
}

vec3 shadingNormal() {
    vec3 dx = dFdx(worldPosition);
    vec3 dy = dFdy(worldPosition);
    vec2 uvDx = dFdx(uv);
    vec2 uvDy = dFdy(uv);
    float side = gl_FrontFacing ? 1.0 : -1.0;
    vec3 n = dot(worldNormal, worldNormal) > 1e-10 ? normalize(worldNormal) : normalize(cross(dx, dy)) * side;
    if (surface.z == 0.0) {
        return n * side;
    }
    vec3 tangent = worldTangent.xyz;
    float handedness = worldTangent.w;
    if (dot(tangent, tangent) < 1e-10) {
        float uvDeterminant = uvDx.x * uvDy.y - uvDx.y * uvDy.x;
        if (abs(uvDeterminant) < 1e-10) {
            return n * side;
        }
        tangent = (dx * uvDy.y - dy * uvDx.y) / uvDeterminant;
        handedness = sign(uvDeterminant) * side;
    }
    vec3 t = normalize(tangent - n * dot(n, tangent));
    vec3 b = cross(n, t) * handedness;
    vec3 mapped = texture(normalTexture, uv).xyz * 2.0 - 1.0;
    mapped.xy *= surface.z;
    return normalize(mat3(t, b, n) * mapped) * side;
}

vec3 lightContribution(vec3 base, float metal, float roughness, vec3 dielectricF0,
                       vec3 n, vec3 v, vec3 l, vec3 radiance) {
    float nDotL = max(dot(n, l), 0.0);
    float nDotV = max(dot(n, v), 1e-4);
    vec3 h = normalize(v + l);
    float nDotH = max(dot(n, h), 0.0);
    float vDotH = max(dot(v, h), 0.0);
    float a = roughness * roughness;
    float a2 = a * a;
    float denominator = nDotH * nDotH * (a2 - 1.0) + 1.0;
    float distribution = a2 / max(PI * denominator * denominator, 1e-8);
    float visibility = 0.5 / max(nDotL * sqrt(nDotV * nDotV * (1.0 - a2) + a2)
                               + nDotV * sqrt(nDotL * nDotL * (1.0 - a2) + a2), 1e-5);
    float schlick = pow(1.0 - vDotH, 5.0);
    vec3 dielectricF = mix(dielectricF0, vec3(specular.a), schlick);
    vec3 metalF = mix(base, vec3(1.0), schlick);
    vec3 reflection = distribution * visibility * mix(dielectricF, metalF, metal);
    vec3 diffuse = (1.0 - dielectricF) * (1.0 - metal) * base / PI;
    return (diffuse + reflection) * radiance * nDotL;
}

void main() {
    vec4 base = baseFactor * texture(baseTexture, uv) * vertexColor;
    if (alphaMode == 1 && base.a < alphaCutoff) {
        discard;
    }
    float alpha = alphaMode == 2 ? base.a : 1.0;
    if (unlit) {
        fragment = vec4(encodeSrgb(base.rgb), alpha);
        return;
    }

    vec4 materialSample = texture(surfaceTexture, uv);
    float roughness = clamp(surface.y * materialSample.g, 0.045, 1.0);
    float metal = clamp(surface.x * materialSample.b, 0.0, 1.0);
    vec3 n = shadingNormal();
    vec3 v = normalize(camera - worldPosition);
    vec3 dielectricF0 = min(vec3(1.0), 0.04 * specular.rgb) * specular.a;
    float ao = mix(1.0, texture(aoTexture, uv).r, surface.w);
    vec3 light = base.rgb * mix(0.52, 0.14, metal) * ao;
    light += lightContribution(base.rgb, metal, roughness, dielectricF0, n, v,
            normalize(vec3(0.35, 0.65, 1.0)), vec3(2.25, 2.14, 2.02));
    light += lightContribution(base.rgb, metal, roughness, dielectricF0, n, v,
            normalize(vec3(-0.75, 0.2, -0.55)), vec3(0.98, 1.13, 1.38));
    light += emissiveFactor * texture(emissiveTexture, uv).rgb;
    fragment = vec4(encodeSrgb(light), alpha);
}
