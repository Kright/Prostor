// gives: const float smokeNoiseMean; const float smokeNoiseSpread; float smokeNoise(vec3 at)

// Cauliflower: balls on balls, warped a little. It repeats after 1 in each direction and is from 0 to 1.
// The mean and the spread are measured, by the test too: another noise has others, and wrong ones make all smoke thicker or none.
const float smokeNoiseMean = 0.584;
const float smokeNoiseSpread = 0.134;

// periods are powers of two; `%` of a number below 0 is not defined
vec3 smokeRandom(ivec3 cell, int period, uint seed) {
  uvec3 p = (uvec3(cell & (period - 1)) + seed * uvec3(17u, 59u, 83u)) * uvec3(1597334677u, 3812015801u, 2798796415u);
  uint h = (p.x ^ p.y ^ p.z) * 1597334677u;
  h ^= h >> 15;
  h *= 2246822519u;
  h ^= h >> 13;
  return normalize(vec3(h & 1023u, (h >> 10) & 1023u, (h >> 20) & 1023u) / 511.5 - 1.0 + 1e-3);
}

float smokeWaves(vec3 at, int period, uint seed) {
  ivec3 cell = ivec3(floor(at));
  vec3 inside = at - vec3(cell);
  vec3 u = inside * inside * inside * (inside * (inside * 6.0 - 15.0) + 10.0);
  float corners[8];
  for (int k = 0; k < 8; k++) {
    ivec3 corner = ivec3(k & 1, (k >> 1) & 1, k >> 2);
    corners[k] = dot(smokeRandom(cell + corner, period, seed), inside - vec3(corner));
  }
  return mix(mix(mix(corners[0], corners[1], u.x), mix(corners[2], corners[3], u.x), u.y),
             mix(mix(corners[4], corners[5], u.x), mix(corners[6], corners[7], u.x), u.y), u.z);
}

// how far the nearest of the points strewn over the cells is
float smokeBalls(vec3 at, int period, uint seed) {
  ivec3 cell = ivec3(floor(at));
  vec3 inside = at - vec3(cell);
  float nearest = 9.0;
  for (int k = 0; k < 27; k++) {
    ivec3 beside = ivec3(k % 3, (k / 3) % 3, k / 9) - 1;
    vec3 to = vec3(beside) + 0.5 + 0.45 * smokeRandom(cell + beside, period, seed) - inside;
    nearest = min(nearest, dot(to, to));
  }
  return sqrt(nearest);
}

float smokeNoise(vec3 at) {
  vec3 warped = at + 0.035 * vec3(smokeWaves(at * 4.0, 4, 1u), smokeWaves(at * 4.0, 4, 2u), smokeWaves(at * 4.0, 4, 3u));
  float sum = 0.52 * smokeBalls(warped * 4.0, 4, 7u) + 0.27 * smokeBalls(warped * 8.0, 8, 8u) + 0.14 * smokeBalls(warped * 16.0, 16, 9u)
    + 0.16 * (0.5 + smokeWaves(at * 4.0, 4, 4u));
  return clamp(sum * 1.25 - 0.12, 0.0, 1.0);
}
