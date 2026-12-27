// gives: vec3 skyIlluminance(uvec2 data, vec3 normal); vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness)
// gives: float sunThrough(uvec2 data, vec3 place)
// gives: vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added)
// gives: vec3 skyBehind(uvec2 data, vec3 from, vec3 direction); vec3 starShare(uvec2 data, vec3 from, vec3 direction)
// takes: smoke_grid, smoke_seen

// The functions of an environment over those of another one, `below_`. Where there is no smoke, `count` is all that is asked for.
layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer SmokeSeenRef { SmokeSeen at[]; };

vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) {
  vec3 nits = below_skyRadiance(SmokeSeenRef(data).at[0].below, from, direction, roughness);
  if (roughness > 0.0 || SmokeSeenRef(data).at[0].count == 0) return nits;
  vec3 added;
  vec3 left = smokeShare(SmokeSeenRef(data).at[0], from, direction, -1.0, added);
  return nits * left + added;
}

vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) {
  vec3 nits = below_skyBehind(SmokeSeenRef(data).at[0].below, from, direction);
  if (SmokeSeenRef(data).at[0].count == 0) return nits;
  vec3 added;
  vec3 left = smokeShare(SmokeSeenRef(data).at[0], from, direction, -1.0, added);
  return nits * left + added;
}

vec3 skyIlluminance(uvec2 data, vec3 normal) {
  return below_skyIlluminance(SmokeSeenRef(data).at[0].below, normal);
}

vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) {
  vec3 share = below_airShare(SmokeSeenRef(data).at[0].below, from, to, added);
  float metres = length(to - from);
  if (SmokeSeenRef(data).at[0].count == 0 || metres < 1e-4) return share;

  vec3 ofSmoke;
  vec3 left = smokeShare(SmokeSeenRef(data).at[0], from, (to - from) / metres, metres, ofSmoke);
  added = added * left + ofSmoke;
  return share * left;
}

float sunThrough(uvec2 data, vec3 place) {
  float below = below_sunThrough(SmokeSeenRef(data).at[0].below, place);
  if (SmokeSeenRef(data).at[0].count == 0 || SmokeSeenRef(data).at[0].castsShadow == 0) return below;
  return below * smokeOfGrid(SmokeSeenRef(data).at[0].cells, SmokeSeenRef(data).at[0].light, place, vec4(0.0, 0.0, 0.0, 1.0)).w;
}

vec3 starShare(uvec2 data, vec3 from, vec3 direction) {
  vec3 share = below_starShare(SmokeSeenRef(data).at[0].below, from, direction);
  if (SmokeSeenRef(data).at[0].count == 0 || share == vec3(0.0)) return share;
  vec3 added;
  return share * smokeShare(SmokeSeenRef(data).at[0], from, direction, -1.0, added);
}
