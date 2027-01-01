// gives: RiverWaves riverWaves(int noise, vec2 p, vec2 blow, float seconds)

struct RiverWaves {
  vec2 lean;     // slope of the water
  float spread;  // squares of the slopes finer than a pixel
  float light;   // wide spots, about 1
};

RiverWaves riverWaves(int noise, vec2 p, vec2 blow, float seconds) {
  float pixel = max(length(dFdx(p)), length(dFdy(p)));
  vec2 across = vec2(-blow.y, blow.x);
  vec2 q = vec2(dot(p, blow), dot(p, across));

  vec3 wide = sampled(noise, p / 341.0 + 0.0007 * seconds * blow).rgb;
  vec2 slope = vec2(0.0);
  float hidden = 0.0;
  // wide of a wave train, its pace and its steepness
  for (int i = 0; i < 4; i++) {
    float size = riverSizes[i];
    vec2 at = vec2(q.x - riverPaces[i] * seconds, q.y * 0.6 + 0.17 * riverPaces[i] * seconds * (i % 2 == 0 ? 1.0 : -1.0)) / size;
    float seen = 1.0 - smoothstep(0.02, 0.09, pixel / size);
    vec2 one = sampled(noise, at).rg - 0.5;
    float steep = riverSlopes[i] * mix(0.45, 1.5, wide.g);
    slope += seen * steep * one;
    hidden += (1.0 - seen * seen) * steep * steep * 0.03;
  }
  return RiverWaves(slope.x * blow + slope.y * across, 0.0012 + hidden, mix(0.8, 1.25, wide.r));
}
