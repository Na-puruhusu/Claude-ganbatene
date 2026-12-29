#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

in vec4 mc_Entity;

out vec2 texcoord;
out vec2 lmcoord;
out vec4 tint;
out vec3 normal;
out vec3 playerPos;
flat out int isWater;

void main() {
    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * viewPos;
    playerPos = (gbufferModelViewInverse * viewPos).xyz;
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    tint = gl_Color;
    normal = gl_Normal;
    isWater = int(mc_Entity.x + 0.5) == 10001 ? 1 : 0;
}
