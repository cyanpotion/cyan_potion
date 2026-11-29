#version 330 core

layout(location = 0) in vec3 position;
layout(location = 1) in vec3 normal;
layout(location = 2) in vec2 texCoord;
layout(location = 3) in vec4 tangent;
layout(location = 4) in vec4 joints0;
layout(location = 5) in vec4 weights0;
layout(location = 6) in vec4 joints1;
layout(location = 7) in vec4 weights1;
layout(location = 8) in vec4 color;

uniform mat4 worldTransform;
uniform mat4 meshTransform;
uniform mat4 viewProjection;
uniform bool skinned;
uniform samplerBuffer joints;

out vec3 worldPosition;
out vec3 worldNormal;
out vec4 worldTangent;
out vec2 uv;
out vec4 vertexColor;

mat4 jointMatrix(float index) {
    int start = int(index) * 4;
    return mat4(texelFetch(joints, start), texelFetch(joints, start + 1),
                texelFetch(joints, start + 2), texelFetch(joints, start + 3));
}

void main() {
    mat4 local = meshTransform;
    if (skinned && dot(weights0 + weights1, vec4(1.0)) > 0.0) {
        local = mat4(0.0);
        for (int i = 0; i < 4; ++i) {
            if (weights0[i] > 0.0) {
                local += weights0[i] * jointMatrix(joints0[i]);
            }
            if (weights1[i] > 0.0) {
                local += weights1[i] * jointMatrix(joints1[i]);
            }
        }
    }
    mat4 model = worldTransform * local;
    vec4 point = model * vec4(position, 1.0);
    worldPosition = point.xyz;
    worldNormal = transpose(inverse(mat3(model))) * normal;
    worldTangent = vec4(mat3(model) * tangent.xyz, tangent.w * sign(determinant(mat3(model))));
    uv = texCoord;
    vertexColor = color;
    gl_Position = viewProjection * point;
}
