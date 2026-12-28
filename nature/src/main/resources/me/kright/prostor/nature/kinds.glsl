// gives: struct GroundNoise; GroundNoise groundNoise(int map, vec2 p[, bool isPlain]); vec2 turnedAside(vec2 p)
// gives: vec3 meadowColor(vec3 grass, vec3 dryGrass, GroundNoise noise, float cover); vec3 heathColor(vec3 heath, GroundNoise noise)
// gives: float skyAtFoot(float cover)
// gives: float litterShare(float upright, GroundNoise noise, float cover, float turf); float heathShare(float height, float heathFrom, GroundNoise noise)
// gives: float bareness(float upright, float rockUnder, GroundNoise noise)
// takes: sampling
// Which kind of ground lies where, and the mean colours of what grows on it: the ground and the grass ask here, so one goes over into the other.
// p: x and z in the world, metres; upright: `y` of the normal

struct GroundNoise {
  vec3 wide;    // of 1130 m
  vec3 middle;  // 97 m
  vec3 fine;    // 13 m
};

vec2 turnedAside(vec2 p) { return vec2(0.83 * p.x - 0.56 * p.y, 0.56 * p.x + 0.83 * p.y); }

// isPlain: without the finest
GroundNoise groundNoise(int map, vec2 p, bool isPlain) {
  GroundNoise noise;
  noise.wide = sampled(map, p / 1130.0).rgb;
  // pushed aside by the wide one, or its spots would stand in rows as seen from above
  noise.middle = sampled(map, (turnedAside(p) + 110.0 * (noise.wide.rg - 0.5)) / 97.0).rgb;
  noise.fine = isPlain ? noise.middle.brg : sampled(map, p / 13.0).rgb;
  return noise;
}

GroundNoise groundNoise(int map, vec2 p) { return groundNoise(map, p, false); }

vec3 meadowColor(vec3 grass, vec3 dryGrass, GroundNoise noise, float cover) {
  vec3 meadow = mix(grass, dryGrass, 0.55 * smoothstep(0.35, 0.80, noise.wide.r));
  meadow = mix(meadow, grass * 0.6, 0.45 * smoothstep(0.45, 0.80, noise.middle.r));
  return meadow * mix(1.0, 0.6, smoothstep(0.35, 0.80, cover));
}

vec3 heathColor(vec3 heath, GroundNoise noise) {
  return heath * mix(vec3(1.10, 1.18, 0.95), vec3(0.93, 0.82, 1.06), noise.middle.b);
}

// turf: the height in its picture, 0.4 on average
float litterShare(float upright, GroundNoise noise, float cover, float turf) {
  return smoothstep(0.80, 0.88, upright + 0.1 * (noise.middle.g - 0.5)) * smoothstep(0.45, 0.62, 0.78 * cover + 0.5 * (noise.fine.g - 0.5) - 0.10 * (turf - 0.4));
}

float heathShare(float height, float heathFrom, GroundNoise noise) {
  return smoothstep(-55.0, 55.0, height - heathFrom + 90.0 * (noise.wide.g - 0.5) + 40.0 * (noise.middle.g - 0.5));
}

// rock lies from about 0.5 on
float bareness(float upright, float rockUnder, GroundNoise noise) {
  return (rockUnder - upright - 0.14 * (noise.middle.g - 0.5)) / 0.10 + 0.9 * (noise.middle.b - 0.5) + 0.8 * (noise.fine.r - 0.5) + 0.5;
}

// 0 to 1, how much of the sky crowns leave to what lies under them
float skyAtFoot(float cover) { return mix(1.0, 0.25, smoothstep(0.1, 0.9, cover)); }
