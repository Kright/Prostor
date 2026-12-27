// gives: float litShare(ShadowSampling sampling, ShadowPlace place)
// takes: light_numbers, shadow_tap
// n x n taps; for a column and a row: the weight of a tap, how far it is between its two texels
float throughTaps(ShadowSampling sampling, ShadowPlace place, vec2 first, int n, mat4x2 weights, mat4x2 parts) {
  ShadowPlane plane = shadowPlane(sampling, place);
  float sum = 0.0;
  for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
    vec2 texel = first + vec2(2 * x - n + 1, 2 * y - n + 1);
    sum += weights[x].x * weights[y].y * litTap(sampling, place, plane, texel, texel + vec2(parts[x].x, parts[y].y));
  }
  return sum;
}

// The share of the light that gets there. A tent weighs texels of a row by 1 3 4 3 1 of 12 or 1 5 12 16 12 5 1 of 52, moved with the place and not by texels
// (Castano, 2013).
float litShare(ShadowSampling sampling, ShadowPlace place) {
  vec2 first = floor(place.at - 0.5) + 0.5;
  vec2 s = place.at - first;
  const vec2 none = vec2(0.0);
  if (sampling.kind == hardwareShadows) return throughTaps(sampling, place, first, 1, mat4x2(vec2(1.0), none, none, none), mat4x2(s, none, none, none));
  if (sampling.kind == tent5Shadows) {
    vec2 a = 4.0 - 3.0 * s, c = 1.0 + 3.0 * s;
    return throughTaps(sampling, place, first, 3, mat4x2(a, vec2(7.0), c, none) / 12.0,
      mat4x2((3.0 - 2.0 * s) / a, (3.0 + s) / 7.0, s / c, none));
  }
  vec2 a = 6.0 - 5.0 * s, b = 28.0 - 11.0 * s, c = 17.0 + 11.0 * s, d = 1.0 + 5.0 * s;
  return throughTaps(sampling, place, first, 4, mat4x2(a, b, c, d) / 52.0,
    mat4x2((5.0 - 4.0 * s) / a, (16.0 - 4.0 * s) / b, (5.0 + 7.0 * s) / c, s / d));
}
