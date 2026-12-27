// gives: bool cloudMayBe(CloudField c, vec2 at, float up, float around); float cloudInside(CloudField c, vec2 at, float up, float detail)
// gives: float cloudMean(float from, float to); float cloudOthers(CloudField c, float up, float rise, float gone); float cloudShade(CloudField c, vec2 at, float up, float detail, float within)
// gives: float cloudTop(CloudField c, vec2 at); float cloudUnevenAt(CloudField c, vec2 at, float up, float detail); vec4 cloudMap(CloudField c, vec2 at, float lod)
// takes: cloud_look, sky_numbers, table

// Where heaped clouds are. `at`: metres in the tile, x and z; `up`: metres over the base; `detail`: metres, nothing finer is asked for.

// `at` in periods
vec4 cloudMap(CloudField c, vec2 at, float lod) {
  return textureLod(sampler2D(textures[c.map], samplers[c.repeating]), at, lod);
}

float cloudFieldAt(CloudField c, vec2 at, float detail) {
  return cloudMap(c, at / cloudTile, max(log2(detail * cloudMapSide / cloudTile), 0.0)).x;
}

// `at` in periods; its layers go up
float cloudBillows(CloudField c, vec3 at, float lod) {
  float layer = fract(at.y) * float(textureSize(sampler2DArray(arrays[c.billows], samplers[c.repeating]), 0).z);
  float lower = floor(layer);
  vec2 both = textureLod(sampler2DArray(arrays[c.billows], samplers[c.repeating]), vec3(at.xz, lower), lod).rg;
  return mix(both.x, both.y, layer - lower);
}

// how much of the field a height asks for
float cloudAsked(CloudField c, float up) {
  float share = clamp(up / c.thickness, 0.0, 1.0);
  return cloudFull(c.cover) * share * sqrt(share);
}

float cloudTop(CloudField c, vec2 at) {
  float over = max(cloudFieldAt(c, at, 0.0) - cloudLeast(c.cover), 0.0);
  return c.thickness * min(pow(over / cloudFull(c.cover), 0.667), 1.0);
}

// How many other clouds are met, in the mean, on the way to a light beyond the first `gone` metres. rise: the sine of its height there
float cloudOthers(CloudField c, float up, float rise, float gone) {
  float full = cloudFull(c.cover);
  float highest = min(pow(c.cover / full, 0.667), 1.0);
  float to = rise > 0.0 ? highest : 0.0;
  float from = min(clamp(up / c.thickness, 0.0, 1.0) + rise * gone / c.thickness, 1.0);
  if (rise > 0.0 ? from >= to : from <= to) return 0.0;

  float all = c.cover * (to - from) - 0.4 * full * (pow(to, 2.5) - pow(from, 2.5));
  return abs(all) * c.thickness / max(abs(rise), 1e-3) / 1500.0;
}

// whether there may be something within `around` metres
bool cloudMayBe(CloudField c, vec2 at, float up, float around) {
  float over = cloudFieldAt(c, at, 0.6 * around) - cloudLeast(c.cover);
  return over + 1.2 * around / cloudReach > cloudAsked(c, up - 0.3 * around);
}

float cloudSoft(float detail) {
  return 10.0 + 0.7 * detail;
}

float cloudOver(CloudField c, vec2 at, float up, float detail) {
  return cloudFieldAt(c, at, detail) - cloudLeast(c.cover) - cloudAsked(c, up);
}

// the periods of billows divide the tile, else they would jump where it repeats
float cloudFirst(CloudField c, vec3 at, float detail) {
  return cloudBillows(c, at * (14.0 / cloudTile), max(log2(detail / 12.0), 0.0));
}

float cloudSecond(CloudField c, vec3 at, float detail) {
  return cloudBillows(c, (at * 58.0 + 20.0 * at.zxy) / cloudTile + 0.37, max(log2(detail / 3.2), 0.0));
}

// for who is inside
float cloudUnevenAt(CloudField c, vec2 at, float up, float detail) {
  vec3 place = vec3(at.x, up, at.y);
  return cloudUneven(cloudFirst(c, place, detail), cloudSecond(c, place, detail));
}

float cloudCut(CloudField c, float over, float eroded, float up, float detail) {
  return min((over - cloudRagged(up / c.thickness) * eroded) * cloudReach / cloudSoft(detail) + 0.5, (up - cloudFloor(c.cover, eroded)) / 25.0);
}

// how far inside: 0 at the edge, from 1 on all of the density
float cloudInside(CloudField c, vec2 at, float up, float detail) {
  float over = cloudOver(c, at, up, detail);
  float edge = 0.5 * cloudSoft(detail) / cloudReach;
  if (over < -edge) return over * cloudReach / cloudSoft(detail) + 0.4;
  if (over > 1.12 * cloudRagged(up / c.thickness) + edge && up > 160.0) return 1.0;

  vec3 place = vec3(at.x, up, at.y);
  float finer = clamp(2.0 - detail / 9.0, 0.0, 1.0);
  float third = finer > 0.0 ? cloudBillows(c, (place * 247.0 - 74.0 * place.zxy) / cloudTile + 0.71, 0.0) : 0.58;
  return cloudCut(c, over, cloudEroded(cloudFirst(c, place, detail), cloudSecond(c, place, detail), mix(0.58, third, finer)), up, detail);
}

// The density for light on its way, coarser and without a branch: its readings wait for nothing
float cloudShade(CloudField c, vec2 at, float up, float detail, float within) {
  vec3 place = vec3(at.x, up, at.y);
  float first = cloudFirst(c, place, detail);
  float second = cloudSecond(c, place, detail);
  float eroded = cloudEroded(first, second, 0.58);
  float isThere = float(up > 0.0 && up < c.thickness && c.cover > 0.0);
  return isThere * cloudDense * mix(1.0, cloudUneven(first, second), within) * clamp(cloudCut(c, cloudOver(c, at, up, detail), eroded, up, detail), 0.0, 1.0);
}

float cloudUpTo(float inside) {
  return inside <= 0.0 ? 0.0 : inside < 1.0 ? 0.5 * inside * inside : inside - 0.5;
}

// the mean density between two places, by how far inside they are: the edge is found between two steps
float cloudMean(float from, float to) {
  return cloudDense * (abs(to - from) < 1e-3 ? clamp(0.5 * (from + to), 0.0, 1.0) : (cloudUpTo(to) - cloudUpTo(from)) / (to - from));
}
