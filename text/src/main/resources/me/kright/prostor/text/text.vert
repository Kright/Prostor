// gives: void main()
layout(push_constant) uniform Push { TextPush push; };
layout(location = 0) out vec2 texel;

void main() {
  GpuLetter letter = push.letters.at[gl_VertexIndex / 6];
  int corner = int[](0, 1, 2, 2, 1, 3)[gl_VertexIndex % 6];
  vec2 at = vec2(corner & 1, corner >> 1) * vec2(letter.size & 0xffff, letter.size >> 16);
  texel = vec2(letter.corner & 0xffff, letter.corner >> 16) + at;
  vec2 place = (vec2(letter.x, letter.y) + push.scale * at) / vec2(push.width, push.height);
  gl_Position = vec4(2.0 * place.x - 1.0, 1.0 - 2.0 * place.y, 0.0, 1.0);
}
