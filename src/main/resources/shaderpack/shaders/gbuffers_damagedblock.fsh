#version 330 compatibility

uniform sampler2D gtexture;

in vec2 texcoord;
in vec4 tint;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

void main() {
    outColor = texture(gtexture, texcoord) * tint;
}
