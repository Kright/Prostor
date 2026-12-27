// gives: float cloudBalls(vec3 at, int period, uint seed); float cloudHeaps(vec2 at, int period, uint seed)
// gives: float cloudWaves(vec3 at, ivec3 period, uint seed)

// Waves and balls at random that repeat after `period` cells, which lie one unit apart.

uint cloudHash(ivec3 cell, ivec3 period, uint seed) {
  // `%` of what is below 0 is undefined
  uvec3 p = (uvec3((cell + 16 * period) % period) + seed * uvec3(17u, 59u, 83u)) * uvec3(1597334677u, 3812015801u, 2798796415u);
  uint h = (p.x ^ p.y ^ p.z) * 1597334677u;
  h ^= h >> 15;
  h *= 2246822519u;
  return h ^ (h >> 13);
}

// -1..1
vec3 cloudRandom(ivec3 cell, ivec3 period, uint seed) {
  uint h = cloudHash(cell, period, seed);
  return vec3(h & 1023u, (h >> 10) & 1023u, (h >> 20) & 1023u) / 511.5 - 1.0;
}

// of Perlin
float cloudWaves(vec3 at, ivec3 period, uint seed) {
  ivec3 cell = ivec3(floor(at));
  vec3 inside = at - vec3(cell);
  vec3 share = inside * inside * inside * (inside * (inside * 6.0 - 15.0) + 10.0);
  float corners[8];
  for (int k = 0; k < 8; k++) {
    ivec3 corner = ivec3(k & 1, (k >> 1) & 1, k >> 2);
    corners[k] = dot(normalize(cloudRandom(cell + corner, period, seed) + 1e-3), inside - vec3(corner));
  }
  return mix(mix(mix(corners[0], corners[1], share.x), mix(corners[2], corners[3], share.x), share.y),
             mix(mix(corners[4], corners[5], share.x), mix(corners[6], corners[7], share.x), share.y), share.z);
}

// 1 in the middle of a ball, 0 far from all
float cloudBalls(vec3 at, int period, uint seed) {
  ivec3 cell = ivec3(floor(at));
  vec3 inside = at - vec3(cell);
  float nearest = 9.0;
  for (int k = 0; k < 27; k++) {
    ivec3 beside = ivec3(k % 3, (k / 3) % 3, k / 9) - 1;
    vec3 to = vec3(beside) + 0.5 + 0.45 * cloudRandom(cell + beside, ivec3(period), seed) - inside;
    nearest = min(nearest, dot(to, to));
  }
  return clamp(1.0 - nearest, 0.0, 1.0);
}

// the same on a plane, of many sizes, that go over into one another without a crease
float cloudHeaps(vec2 at, int period, uint seed) {
  ivec2 cell = ivec2(floor(at));
  vec2 inside = at - vec2(cell);
  float sum = 0.0;
  for (int k = 0; k < 25; k++) {
    ivec2 beside = ivec2(k % 5, k / 5) - 2;
    vec3 moved = cloudRandom(ivec3(cell + beside, 0), ivec3(period), seed);
    vec2 to = vec2(beside) + 0.5 + 0.45 * moved.xy - inside;
    sum += exp(-9.0 * dot(to, to) * (1.35 + 0.65 * moved.z));
  }
  return clamp(1.0 + log(sum + 1e-6) / 9.0, 0.0, 1.2);
}
