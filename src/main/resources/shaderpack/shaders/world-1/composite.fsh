#version 330 compatibility

uniform sampler2D colortex0;

in vec2 texcoord;

/* DRAWBUFFERS:0 */
layout(location = 0) out vec4 outColor;

void main() {
    outColor = texture(colortex0, texcoord);
}
