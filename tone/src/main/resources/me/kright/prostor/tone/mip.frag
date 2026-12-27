// gives: void main()
// takes: light, table
#extension GL_EXT_multiview : require
layout(push_constant) uniform Push { MipPush push; };
layout(location = 0) out vec4 mean;

// Of `from` texels in a row, halved to `to` and rounded down, two and a bit lie under the texel `i`. A tap between the first two and one on the third:
// their places in x and y, their weights in z and w.
vec4 taps(int i, int from, int to) {
  if (from == 1) return vec4(0.5, 0.5, 1.0, 0.0);
  if (from == 2 * to) return vec4(2 * i + 1, 0.0, 1.0, 0.0);
  float ofTwo = float(2 * to - i);
  return vec4(2.0 * i + 0.5 + to / ofTwo, 2.0 * i + 2.5, ofTwo / from, float(i + 1) / from);
}

void main() {
  ivec2 from = textureSize(sampler2DArray(arrays[push.from], samplers[push.linear]), 0).xy;
  ivec2 to = max(from / 2, 1);
  vec4 x = taps(int(gl_FragCoord.x), from.x, to.x);
  vec4 y = taps(int(gl_FragCoord.y), from.y, to.y);
  mean = vec4(0.0);
  for (int j = 0; j < 2; j++) {
    for (int i = 0; i < 2; i++) {
      float weight = x[2 + i] * y[2 + j];
      if (weight > 0.0) mean += weight * textureLod(sampler2DArray(arrays[push.from], samplers[push.linear]), vec3(vec2(x[i], y[j]) / vec2(from), gl_ViewIndex), 0.0);
    }
  }
  mean.rgb = inFormat(mean.rgb);
}
