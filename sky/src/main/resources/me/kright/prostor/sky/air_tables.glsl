// gives: const float skyKept; float skyRiseOfShare(float share)
// gives: vec2 skyShare(ivec2 texel, ivec2 size); vec3 skyGroundLight(int groundLight, int linear, float rise)
// gives: vec3 skyScattered(SkyPlanet p, int scattered, int linear, float height, float rise)
// gives: vec3 skySunOnGround(SkyPlanet p, int transmittance, int linear, float rise, float discRadius)
// gives: vec3 skyTransmittance(SkyPlanet p, int transmittance, int linear, float height, float rise)
// takes: air, sky_numbers, table

// Three tables of a planet: they depend on its air alone. A texel at an edge stands for the edge.

const float skyKept = 32768.0;    // light scattered at dusk is too faint for a half without it

vec2 skyTexel(vec2 share, ivec2 size) {
  return (share * vec2(size - 1) + 0.5) / vec2(size);
}

// 0 and 1 for the first and the last texel
vec2 skyShare(ivec2 texel, ivec2 size) {
  return vec2(texel) / vec2(max(size - 1, ivec2(1)));
}

// What is left of light from outside. By the way through the air, after Bruneton and Neyret 2008; under the horizon as at it
vec3 skyTransmittance(SkyPlanet p, int transmittance, int linear, float height, float rise) {
  float horizon2 = airHorizon2(p, height);
  float horizon = sqrt(horizon2);
  float whole2 = airHorizon2(p, p.airHeight);
  float along = max((p.radius + height) * rise, -horizon);
  float root = sqrt(along * along + whole2 - horizon2);
  float metres = along > 0.0 ? (whole2 - horizon2) / (along + root) : root - along;
  float least = p.airHeight - height;
  float most = horizon + sqrt(whole2);
  vec2 share = vec2((metres - least) / (most - least), horizon / sqrt(whole2));
  return textureLod(sampler2D(textures[transmittance], samplers[linear]), skyTexel(clamp(share, 0.0, 1.0), skyTransmittanceSize), 0.0).rgb;
}

// Half of a table is for a sun under the horizon, evenly to 20 degrees, for there its light falls twice with every half a degree; farther
// down there is none. The other half is the finer the lower the sun stands
float skyShareOfRise(float rise) {
  return rise < 0.0 ? 0.5 + 0.5 * max(rise / 0.35, -1.0) : 0.5 + 0.625 * rise / (rise + 0.25);
}

float skyRiseOfShare(float share) {
  float side = share - 0.5;
  return side < 0.0 ? 0.7 * side : 0.25 * side / (0.625 - side);
}

// light that has been scattered more than once: cd/m2 for a lux of the sun above the air, the same from all sides
vec3 skyScattered(SkyPlanet p, int scattered, int linear, float height, float rise) {
  vec2 share = vec2(skyShareOfRise(rise), pow(clamp(height / p.airHeight, 0.0, 1.0), 1.0 / 3.0));
  return textureLod(sampler2D(textures[scattered], samplers[linear]), skyTexel(share, skyScatteredSize), 0.0).rgb / skyKept;
}

// the light of the sky on the ground: lux for a lux of the sun above the air
vec3 skyGroundLight(int groundLight, int linear, float rise) {
  vec2 at = skyTexel(vec2(skyShareOfRise(rise), 0.0), ivec2(skyScatteredSize.x, 1));
  return textureLod(sampler2D(textures[groundLight], samplers[linear]), at, 0.0).rgb / skyKept;
}

// what the ground sends back of the sun alone
vec3 skySunOnGround(SkyPlanet p, int transmittance, int linear, float rise, float discRadius) {
  return skyTransmittance(p, transmittance, linear, 0.0, rise) * airDiscAbove(p, 0.0, rise, discRadius) * max(rise, 0.0);
}
