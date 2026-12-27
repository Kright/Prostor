// gives: struct SkyWay; SkyWay skyWayAt(SkyEye eye, float around, float above); SkyWay skyWayTo(SkyEye eye, vec3 direction)
// gives: float skyAboveOf(SkyEye eye, float part)
// gives: vec2 skySplitOf(ivec2 texel, ivec2 size, out bool isGround); vec2 skySplitTexel(SkyWay way, ivec2 size)
// gives: vec3 skyDirection(SkyEye eye, float around, float above); vec3 skyMirrored(int mirrored, int linear, SkyWay way, float roughness)
// gives: vec3 skySeen(int seen, int linear, SkyWay way, int layer)
// takes: air, sky_numbers, table

// Tables of one eye, by direction. Around: from the azimuth of the sun, so the brightest place of the sky stands on a texel.
// Up and down: from the horizon, by the square root of the angle, half of the rows above it and half below: 128 rows stand 0.02, 0.09,
// 0.2 degrees from it.

// around: 0..1; above: radians over the horizon; part: -1 straight down, 0 at the horizon, 1 straight up
struct SkyWay { float around; float above; float part; };

// above: radians over the horizon
SkyWay skyWayAt(SkyEye eye, float around, float above) {
  SkyWay way;
  way.around = around;
  way.above = above;
  way.part = way.above < 0.0 ? -sqrt(min(-way.above / (0.5 * skyPi - eye.dip), 1.0)) : sqrt(min(way.above / (0.5 * skyPi + eye.dip), 1.0));
  return way;
}

SkyWay skyWayTo(SkyEye eye, vec3 direction) {
  return skyWayAt(eye, (atan(direction.x, direction.z) - eye.azimuth) / (2.0 * skyPi), atan(direction.y, length(direction.xz)) + eye.dip);
}

float skyAboveOf(SkyEye eye, float part) {
  return part < 0.0 ? -part * part * (0.5 * skyPi - eye.dip) : part * part * (0.5 * skyPi + eye.dip);
}

vec3 skyDirection(SkyEye eye, float around, float above) {
  float azimuth = 2.0 * skyPi * around + eye.azimuth;
  float elevation = above - eye.dip;
  return vec3(cos(elevation) * sin(azimuth), sin(elevation), cos(elevation) * cos(azimuth));
}

// the direction of a texel of a table cut at the horizon; `isGround` for the lower half
vec2 skySplitOf(ivec2 texel, ivec2 size, out bool isGround) {
  int rows = size.y / 2;
  isGround = texel.y < rows;
  float part = float(isGround ? rows - 1 - texel.y : texel.y - rows) / float(rows - 1);
  return vec2(float(texel.x) / float(size.x), isGround ? -part : part);
}

vec2 skySplitTexel(SkyWay way, ivec2 size) {
  float rows = float(size.y / 2);
  bool isGround = way.above < 0.0;
  return vec2(way.around * float(size.x) + 0.5, rows + (isGround ? -0.5 : 0.5) + way.part * (rows - 1.0));
}

vec3 skySeen(int seen, int linear, SkyWay way, int layer) {
  return textureLod(sampler2DArray(arrays[seen], samplers[linear]), vec3(skySplitTexel(way, skySeenSize) / vec2(skySeenSize), layer), 0.0).rgb;
}

// what a rough mirror sees; the layers are of the roughness 0.25, 0.5, 0.75 and 1
vec3 skyMirrored(int mirrored, int linear, SkyWay way, float roughness) {
  float layer = max(4.0 * roughness - 1.0, 0.0);
  float lower = min(floor(layer), 2.0);
  vec2 at = vec2(way.around * float(skyMirroredSize.x) + 0.5, 0.5 + (0.5 + 0.5 * way.part) * float(skyMirroredSize.y - 1)) / vec2(skyMirroredSize);
  return mix(textureLod(sampler2DArray(arrays[mirrored], samplers[linear]), vec3(at, lower), 0.0).rgb,
             textureLod(sampler2DArray(arrays[mirrored], samplers[linear]), vec3(at, lower + 1.0), 0.0).rgb, min(layer - lower, 1.0));
}
