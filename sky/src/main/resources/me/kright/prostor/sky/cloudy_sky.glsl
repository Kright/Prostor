// gives: vec3 skyIlluminance(uvec2 data, vec3 normal); vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness)
// gives: float sunThrough(uvec2 data, vec3 place)
// gives: vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added); vec4 cloudsBefore(CloudsSeen c, vec3 from, vec3 direction, float roughness)
// gives: vec3 skyBehind(uvec2 data, vec3 from, vec3 direction); vec3 starShare(uvec2 data, vec3 from, vec3 direction)
// takes: cloud_air, cloud_around, cloud_look, cloud_ways, eye_tables, sky_numbers, table

// The functions of the environment over those of a clear sky, `clear_`. Where there are no clouds, `isNone` is all that is asked for.
layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer CloudsSeenRef { CloudsSeen at[]; };

float cloudsOpenAt(CloudsSeen c, SkyPlanet planet, vec3 place) {
  float rise = max(c.toLight.y, 0.02);
  float height = max(c.originHeight + place.y, 0.0);
  float metres = height < c.base ? cloudWayTo(planet, height, rise, c.base) : 0.0;
  // back down to the base for who is over it
  if (height > c.base) metres = -(height - c.base) / rise;
  vec2 at = place.xz + normalize(c.toLight.xz + 1e-6) * (sqrt(1.0 - rise * rise) * metres) + vec2(c.shiftX, c.shiftZ);
  vec2 seen = textureLod(sampler2D(textures[c.shadow], samplers[c.repeating]), at / cloudTile, 0.0).rg;
  if (height <= c.base) return seen.r;

  // among them: as if they were even from the base up to their height; of one that lets nothing through the depth is that of such a height
  float share = (height - c.base) / c.thickness;
  float depth = mix(0.8 * cloudDense * c.thickness * seen.g / rise, -log(max(seen.r, 0.004)), smoothstep(0.004, 0.05, seen.r));
  return exp(-depth * clamp(1.0 - share / max(seen.g, 0.01), 0.0, 1.0));
}

// of a picture that was drawn for another eye. wide: radians, of a lobe
vec4 cloudsSeenIn(CloudsSeen c, int picture, float scale, vec3 toKey, vec3 place, float wide) {
  float side = float(textureSize(sampler2D(textures[picture], samplers[c.linear]), 0).x);
  float mip = wide > 0.0 ? log2(max(wide * side * 0.35, 1.01)) : 0.0;
  vec4 seen = textureLod(sampler2D(textures[picture], samplers[c.linear]), cloudPlace(place + toKey), mip);
  return vec4(seen.rgb / scale, seen.a);
}

// low: what is seen of the heaped ones. The thin ones are so thin that they stand where they are now exactly in both pictures, whose light is of two moments: by a low sun
// it is another in half a second
vec4 cloudsWithHigh(CloudsSeen c, SkyPlanet planet, vec3 from, vec3 direction, float height, float wide, vec4 low) {
  if (c.hasHigh == 0) return low;

  float metres = height < c.highBase - 100.0 ? cloudWayTo(planet, height, direction.y, c.highBase) : 1e5;
  vec3 place = from + direction * metres;
  vec4 high = mix(cloudsSeenIn(c, c.first.high, c.first.scaleHigh, c.first.toKeyHigh, place, wide),
                  cloudsSeenIn(c, c.second.high, c.second.scaleHigh, c.second.toKeyHigh, place, wide), c.share);
  return vec4(high.rgb * low.a + low.rgb, high.a * low.a);
}

// Clouds by the pictures of the upper half of directions, for who is under them and for all that mirrors them: a surface pays for each line of this, taken or not. A direction
// that is not under the horizon
vec4 cloudsMirrored(CloudsSeen c, vec3 from, vec3 direction, float roughness) {
  SkyPlanet planet = SkyDataRef(c.sky).at[0].eye.planet;
  float height = max(c.originHeight + from.y, 0.5);
  // the pictures of who is under clouds end at the horizontal, which from a height is over the horizon: what is between them is their edge, wider the lower it is, or it would be strips
  float wide = max(roughness * roughness, 4.0 * (c.lowest - direction.y));
  direction.y = max(direction.y, c.lowest);
  // turned by the middle of the layer
  vec3 place = from + direction * (height < c.middle - 100.0 ? cloudWayTo(planet, height, direction.y, c.middle) : 1e4);
  vec4 low = mix(cloudsSeenIn(c, c.first.low, c.first.scale, c.first.toKey, place, wide),
                 cloudsSeenIn(c, c.second.low, c.second.scale, c.second.toKey, place, wide), c.share);
  return cloudsWithHigh(c, planet, from, direction, height, wide, low);
}

// for an eye that is near clouds or over them
vec4 cloudsUp(CloudsSeen c, vec3 from, vec3 direction, float roughness, bool isUnderHorizon) {
  SkyPlanet planet = SkyDataRef(c.sky).at[0].eye.planet;
  vec4 low = cloudsAround(CloudsAroundRef(c.around).at[0], planet, from, direction, -1.0, roughness * roughness);
  if (isUnderHorizon) return low;

  float wide = max(roughness * roughness, -4.0 * direction.y);
  direction.y = max(direction.y, 0.0);
  return cloudsWithHigh(c, planet, from, direction, max(c.originHeight + from.y, 0.5), wide, low);
}

// What clouds have before the sky, in a direction that is not under the horizon. rgb: their light with the air before them, cd/m2; a: the share they let through of what
// is behind them, of stars too. Not for a `CloudsSeen` that `isNone`
vec4 cloudsBefore(CloudsSeen c, vec3 from, vec3 direction, float roughness) {
  return c.isUp != 0 ? cloudsUp(c, from, direction, roughness, false) : cloudsMirrored(c, from, direction, roughness);
}

vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) {
  if (CloudsSeenRef(data).at[0].isNone != 0) return clear_skyBehind(CloudsSeenRef(data).at[0].sky, from, direction);

  CloudsSeen c = CloudsSeenRef(data).at[0];
  SkyData sky = SkyDataRef(c.sky).at[0];
  SkyWay way = skyWayTo(sky.eye, direction);
  bool isUnder = way.above < 0.0;
  if (isUnder && c.isUp == 0) return skySeen(c.seen, sky.eye.linear, way, 0) / sky.eye.scale;

  vec4 clouds = c.isUp != 0 ? cloudsUp(c, from, direction, 0.0, isUnder) : cloudsMirrored(c, from, direction, 0.0);
  vec3 nits = isUnder ? cloudGround(cloudAirOf(c.air, c.linear, sky.eye.scale), sky, way, direction.y) : clear_skyBehind(c.sky, from, direction);
  return max(nits * clouds.a + clouds.rgb, 0.0);
}

// cd/m2 in the direction itself, or in a narrow lobe around it
vec3 cloudsSharp(CloudsSeen c, SkyData sky, vec3 from, vec3 direction, float roughness) {
  SkyWay way = skyWayTo(sky.eye, direction);
  if (way.above < 0.0) {
    // from the table of who is under clouds, which has no mips, it is the same for each roughness
    float mip = log2(max(roughness * roughness * 0.175 * float(textureSize(sampler2DArray(arrays[c.seen], samplers[c.under]), 0).x), 1.0));
    return textureLod(sampler2DArray(arrays[c.seen], samplers[c.under]), vec3(skySplitTexel(way, skySeenSize) / vec2(skySeenSize), 0.0), mip).rgb / sky.eye.scale;
  }

  vec4 clouds = cloudsMirrored(c, from, direction, roughness);
  vec3 nits = roughness > 0.0 ? skySeen(sky.seen, sky.eye.linear, way, 1) / sky.eye.scale : clear_skyRadiance(c.sky, from, direction, 0.0);
  return max(nits * clouds.a + clouds.rgb, 0.0);
}

vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) {
  if (CloudsSeenRef(data).at[0].isNone != 0) return clear_skyRadiance(CloudsSeenRef(data).at[0].sky, from, direction, roughness);

  CloudsSeen c = CloudsSeenRef(data).at[0];
  SkyData sky = SkyDataRef(c.sky).at[0];
  float ofRough = min(16.0 * roughness * roughness, 1.0);
  vec3 nits = ofRough < 1.0 ? cloudsSharp(c, sky, from, direction, roughness) : vec3(0.0);
  if (ofRough == 0.0) return nits;

  vec3 rough = skyMirrored(c.mirrored, sky.eye.linear, skyWayTo(sky.eye, direction), roughness) / sky.eye.scale;
  return mix(nits, rough, ofRough);
}

vec3 skyIlluminance(uvec2 data, vec3 normal) {
  if (CloudsSeenRef(data).at[0].isNone != 0) return clear_skyIlluminance(CloudsSeenRef(data).at[0].sky, normal);
  return clear_skyIlluminance(CloudsSeenRef(data).at[0].cloudy, normal);
}

vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) {
  vec3 share = clear_airShare(CloudsSeenRef(data).at[0].sky, from, to, added);
  if (CloudsSeenRef(data).at[0].isNone != 0) return share;

  CloudsSeen c = CloudsSeenRef(data).at[0];
  vec4 glow = texelFetch(sampler2D(textures[c.air], samplers[c.linear]), ivec2(0, 0), 0);
  added = glow.a * added + (1.0 - share) * glow.rgb / SkyDataRef(c.sky).at[0].eye.scale;
  if (c.isUp == 0 || from == to) return share;

  float metres = length(to - from);
  vec4 clouds = cloudsAround(CloudsAroundRef(c.around).at[0], SkyDataRef(c.sky).at[0].eye.planet, from, (to - from) / metres, metres, 0.0);
  added = added * clouds.a + clouds.rgb;
  return share * clouds.a;
}

float sunThrough(uvec2 data, vec3 place) {
  if (CloudsSeenRef(data).at[0].isNone != 0) return 1.0;

  CloudsSeen c = CloudsSeenRef(data).at[0];
  return cloudsOpenAt(c, SkyDataRef(c.sky).at[0].eye.planet, place);
}

vec3 starShare(uvec2 data, vec3 from, vec3 direction) {
  vec3 share = clear_starShare(CloudsSeenRef(data).at[0].sky, from, direction);
  if (CloudsSeenRef(data).at[0].isNone != 0 || share == vec3(0.0)) return share;
  return share * cloudsBefore(CloudsSeenRef(data).at[0], from, direction, 0.0).a;
}
