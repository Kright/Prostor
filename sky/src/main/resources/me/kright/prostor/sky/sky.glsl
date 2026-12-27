// gives: vec3 skyIlluminance(uvec2 data, vec3 normal); vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness)
// gives: float sunThrough(uvec2 data, vec3 place)
// gives: vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added)
// gives: vec3 skyBehind(uvec2 data, vec3 from, vec3 direction); vec3 starShare(uvec2 data, vec3 from, vec3 direction)
// takes: air, air_bend, air_tables, eye_tables, places, sky_numbers, table
layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer SkyDataRef { SkyData at[]; };

// the place of the moon that looks along `normal`, against the mean of its full disc
float moonBrightness(SkyFace face, vec3 normal) {
  vec3 place = turned(face.toMoon, normal);
  vec2 at = vec2(place.y, -place.z) * sqrt(2.0 / max(1.0 + place.x, 1e-6)) / moonMapHalfWidth;
  return textureLod(sampler2D(textures[face.map], samplers[face.trilinear]), 0.5 + 0.5 * at, face.mip).r;
}

// The disc of the moon in a direction, cd/m2 above the air: lit from the side of the sun by the law of Lommel and Seeliger, so a full one is as bright at the edge as in
// the middle, and evenly by the Earth. Its edge goes over a pixel
vec3 moonDisc(SkyFace face, MoonSeen seen, SkyBody body, vec3 direction) {
  vec3 aside = cross(cross(body.towards, direction), body.towards) / sin(body.radius);
  float outside = length(aside);
  float share = clamp(0.5 + (1.0 - outside) * body.radius / face.pixel, 0.0, 1.0);
  if (share == 0.0) return vec3(0.0);

  aside /= max(outside, 1.0);
  float toEye = sqrt(max(1.0 - dot(aside, aside), 0.0));
  vec3 normal = aside - body.towards * toEye;
  float toSun = dot(normal, body.litFrom);
  float shade = toSun > 0.0 ? toSun / (toSun + toEye) : 0.0;
  return (body.disc * (seen.lit * shade) + body.dark * seen.dark) * (share * moonBrightness(face, normal));
}

// The same of the sun: the edge is darker, a share of 0.6 as in green light. It goes over a pixel too, or the glare of a low sun goes by jerks, a row of pixels after another
vec3 sunDisc(SkyFace face, SkyBody body, vec3 direction) {
  float outside = length(cross(cross(body.towards, direction), body.towards)) / sin(body.radius);
  float share = clamp(0.5 + (1.0 - outside) * body.radius / face.pixel, 0.0, 1.0);
  return body.disc * (share * (0.4 + 0.6 * sqrt(max(1.0 - outside * outside, 0.0))));
}

// of the data where they lie: a copy that is indexed made a street with smoke 21 % slower
vec3 skyDisc(uvec2 data, int i, vec3 direction) {
  if (dot(direction, SkyDataRef(data).at[0].bodies[i].towards) < 0.9) return vec3(0.0);
  SkyBody body = SkyDataRef(data).at[0].bodies[i];
  direction = airUnbent(SkyDataRef(data).at[0].bend, direction);
  return body.isMoon != 0 ? moonDisc(SkyDataRef(data).at[0].face, SkyDataRef(data).at[0].moon, body, direction) : sunDisc(SkyDataRef(data).at[0].face, body, direction);
}

vec3 skyRadiance(uvec2 data, vec3 from, vec3 direction, float roughness) {
  SkyData sky = SkyDataRef(data).at[0];
  SkyWay way = skyWayTo(sky.eye, direction);
  vec3 sharp = skySeen(sky.seen, sky.eye.linear, way, 1);
  if (roughness == 0.0) {
    vec3 discs = vec3(0.0);
    if (way.above >= 0.0 && sky.face.hasDiscs != 0) {
      for (int i = 0; i < sky.eye.bodyCount; i++) discs += skyDisc(data, i, direction);
      // stars that are drawn as points are not in the glow as well
      discs -= sky.face.starlight;
      if (discs != vec3(0.0)) discs *= skyTransmittance(sky.eye.planet, sky.eye.transmittance, sky.eye.linear, sky.eye.height, direction.y);
    }
    return max(sharp / sky.eye.scale + discs, 0.0);
  }

  vec3 rough = skyMirrored(sky.mirrored, sky.eye.linear, way, roughness);
  // the width of a lobe goes with the square of roughness
  return mix(sharp, rough, min(16.0 * roughness * roughness, 1.0)) / sky.eye.scale;
}

vec3 skyBehind(uvec2 data, vec3 from, vec3 direction) {
  return skyRadiance(data, from, direction, 0.0);
}

vec3 skyIlluminance(uvec2 data, vec3 normal) {
  SkyData sky = SkyDataRef(data).at[0];
  float around = (atan(normal.x, normal.z) - sky.eye.azimuth) / (2.0 * skyPi);
  float up = 0.5 + atan(normal.y, length(normal.xz)) / skyPi;
  vec2 at = vec2(around * float(skyIlluminanceSize.x) + 0.5, 0.5 + up * float(skyIlluminanceSize.y - 1)) / vec2(skyIlluminanceSize);
  return textureLod(sampler2D(textures[sky.illuminance], samplers[sky.eye.linear]), at, 0.0).rgb / sky.eye.scale;
}

vec3 airShare(uvec2 data, vec3 from, vec3 to, out vec3 added) {
  added = vec3(0.0);
  float metres = length(to - from);
  if (metres <= SkyDataRef(data).at[0].eye.clear) return vec3(1.0);

  SkyData sky = SkyDataRef(data).at[0];
  vec3 direction = (to - from) / metres;
  SkyWay way = skyWayTo(sky.eye, direction);
  float end = airEnd(sky.eye.planet, sky.eye.height, direction.y, way.above);
  // the ground of a world may lie under that of the planet, and the air goes on there
  float inAir = way.above < 0.0 ? metres : min(metres, end);
  vec3 depth = airDepth(sky.eye.planet, clamp(from.y + sky.eye.originHeight, 0.0, sky.eye.planet.airHeight), direction.y, inAir);

  float slice = pow(min(metres / end, 1.0), 1.0 / 3.0) * float(skySlices - 1);
  int near = min(int(slice), skySlices - 2);
  vec2 inTile = skySplitTexel(SkyWay(fract(way.around), way.above, way.part), skyAerialSize);
  vec2 tile = vec2(skyAerialSize.x + 1, skyAerialSize.y);
  vec2 all = tile * vec2(skySlicesAcross, skySlices / skySlicesAcross);
  vec2 nearTile = vec2(near % skySlicesAcross, near / skySlicesAcross);
  vec2 farTile = vec2((near + 1) % skySlicesAcross, (near + 1) / skySlicesAcross);
  vec3 given = mix(textureLod(sampler2D(textures[sky.aerial], samplers[sky.eye.linear]), (nearTile * tile + inTile) / all, 0.0).rgb,
                   textureLod(sampler2D(textures[sky.aerial], samplers[sky.eye.linear]), (farTile * tile + inTile) / all, 0.0).rgb, slice - float(near));
  added = skySeen(sky.seen, sky.eye.linear, way, 0) / sky.eye.scale * given * airTaken(depth);
  return exp(-depth);
}

// what the air takes is in the numbers of the light
float sunThrough(uvec2 data, vec3 place) {
  return 1.0;
}

vec3 starShare(uvec2 data, vec3 from, vec3 direction) {
  SkyData sky = SkyDataRef(data).at[0];
  if (skyWayTo(sky.eye, direction).above < 0.0) return vec3(0.0);
  vec3 stands = airUnbent(sky.bend, direction);
  for (int i = 0; i < sky.eye.bodyCount; i++) {
    if (dot(stands, SkyDataRef(data).at[0].bodies[i].towards) > cos(SkyDataRef(data).at[0].bodies[i].radius)) return vec3(0.0);
  }
  return skyTransmittance(sky.eye.planet, sky.eye.transmittance, sky.eye.linear, sky.eye.height, direction.y);
}
