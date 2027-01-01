// gives: vec3 skyIlluminance(uvec2 data, vec3 normal); vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness)
// gives: float sunThrough(uvec2 data, vec3 place)
// gives: vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added)
// gives: vec3 skyBehind(uvec2 data, vec3 from, vec3 direction); vec3 starShare(uvec2 data, vec3 from, vec3 direction)

// The light of a town in the haze over it, added to the sky `below_`: most of it low, where the way through lit air is long.
layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer SceneryGlowRef { SceneryGlowSeen at[]; };

vec3 townGlow(SceneryGlowSeen glow, float up) {
  return glow.nits * (0.12 + 0.88 * exp(-7.0 * max(up, 0.0)));
}

vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) {
  SceneryGlowSeen glow = SceneryGlowRef(data).at[0];
  return below_skyRadiance(glow.below, from, direction, roughness) + townGlow(glow, mix(direction.y, 0.3, roughness));
}

vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) {
  SceneryGlowSeen glow = SceneryGlowRef(data).at[0];
  return below_skyBehind(glow.below, from, direction) + townGlow(glow, direction.y);
}

vec3 skyIlluminance(uvec2 data, vec3 normal) {
  SceneryGlowSeen glow = SceneryGlowRef(data).at[0];
  // the mean of the upper half
  return below_skyIlluminance(glow.below, normal) + 3.14 * 0.24 * glow.nits * (0.5 + 0.5 * normal.y);
}

vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) {
  SceneryGlowSeen glow = SceneryGlowRef(data).at[0];
  vec3 share = below_airShare(glow.below, from, to, added);
  added += glow.nits * (1.0 - exp(-length(to - from) / glow.reach));
  return share;
}

float sunThrough(uvec2 data, vec3 place) {
  return below_sunThrough(SceneryGlowRef(data).at[0].below, place);
}

vec3 starShare(uvec2 data, vec3 from, vec3 direction) {
  return below_starShare(SceneryGlowRef(data).at[0].below, from, direction);
}
