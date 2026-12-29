#version 330 compatibility

uniform mat4 gbufferModelViewInverse;

out vec2 texcoord;
out vec2 lmcoord;
out vec4 tint;
out vec3 normal;
out vec3 playerPos;

void main() {
    vec4 viewPos = gl_ModelViewMatrix * gl_Vertex;
    gl_Position = gl_ProjectionMatrix * viewPos;
    playerPos = (gbufferModelViewInverse * viewPos).xyz;
    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;
    lmcoord = (gl_TextureMatrix[1] * gl_MultiTexCoord1).xy;
    tint = gl_Color;
    normal = gl_Normal;
    // 斜めの板(草や花)は地面と同じ向きとして照らす。板の線が目立たなくなる
    if (abs(normal.y) < 0.3 && abs(normal.x) > 0.3 && abs(normal.z) > 0.3) normal = vec3(0.0, 1.0, 0.0);
}
