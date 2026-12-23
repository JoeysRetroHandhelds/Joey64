#version 450
// Sharp pixels in one pass (vk_sharp.cpp): one triangle over the picture's rectangle (the viewport).
void main() { gl_Position = vec4(gl_VertexIndex == 1 ? 3.0 : -1.0, gl_VertexIndex == 2 ? 3.0 : -1.0, 0.0, 1.0); }
