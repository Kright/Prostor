// gives: struct SkyRay; SkyRay skyRayOf(SkyEye eye, vec3 direction, float above); vec3 skyGround(SkyEye eye, int groundLight, SkyRay ray)
// gives: vec3 skySource(SkyEye eye, SkyRay ray, float metres, vec4 means)
// gives: void skyGather(SkyEye eye, SkyRay ray, float from, float to, inout vec3 light, inout vec3 through)
// takes: air, air_tables

// what a ray gathers of the light of the sun and the moon and of the night

struct SkyRay { float rise; float above; float end; vec2 cosines; };    // cosines: to each of the bodies

SkyRay skyRayOf(SkyEye eye, vec3 direction, float above) {
  SkyRay ray;
  ray.rise = direction.y;
  ray.above = above;
  ray.end = airEnd(eye.planet, eye.height, direction.y, above);
  ray.cosines = vec2(dot(direction, eye.bodies[0].towards), dot(direction, eye.bodies[1].towards));
  return ray;
}

// not `eye.bodies[i]`: by an index that is no constant the copy of the eye stays in memory, and the march takes three times longer
SkyBody skyBodyOf(SkyEye eye, int i) {
  if (i == 0) return eye.bodies[0];
  return eye.bodies[1];
}

// cd/m2 for each metre of the air of `means`, at a place of the ray
vec3 skySource(SkyEye eye, SkyRay ray, float metres, vec4 means) {
  float height = airHeightAt(eye.planet, eye.height, ray.rise, metres);
  vec3 scattering = airScattering(eye.planet, means);
  // of the night the upper half alone
  vec3 source = 0.5 * eye.planet.nightLight * scattering;
  for (int i = 0; i < eye.bodyCount; i++) {
    SkyBody body = skyBodyOf(eye, i);
    float rise = airRiseAt(eye.planet, eye.height, body.towards.y, metres, ray.cosines[i], height);
    vec3 once = vec3(0.0);
    for (int k = 0; k < skyLayers; k++) {
      SkyLayer layer = eye.planet.layers[k];
      once += layer.scattering * (means[k] * airPhase(layer.forward, ray.cosines[i]));
    }
    vec3 left = skyTransmittance(eye.planet, eye.transmittance, eye.linear, height, rise) * airDiscAbove(eye.planet, height, rise, body.radius);
    source += body.illuminance * (left * once + skyScattered(eye.planet, eye.scattered, eye.linear, height, rise) * scattering);
  }
  return source;
}

// adds what arises between two places of the ray and comes to the eye
void skyGather(SkyEye eye, SkyRay ray, float from, float to, inout vec3 light, inout vec3 through) {
  vec4 means = airBetween(eye.planet, airHeightAt(eye.planet, eye.height, ray.rise, from), airHeightAt(eye.planet, eye.height, ray.rise, to));
  vec3 extinction = airExtinction(eye.planet, means);
  light += through * airLit(extinction, to - from) * skySource(eye, ray, 0.5 * (from + to), means);
  through *= exp(-extinction * (to - from));
}

// the ground of the planet at the end of a ray, cd/m2
vec3 skyGround(SkyEye eye, int groundLight, SkyRay ray) {
  vec3 lux = skyPi * eye.planet.nightLight;
  for (int i = 0; i < eye.bodyCount; i++) {
    SkyBody body = skyBodyOf(eye, i);
    float rise = airRiseAt(eye.planet, eye.height, body.towards.y, ray.end, ray.cosines[i], 0.0);
    lux += body.illuminance * (skySunOnGround(eye.planet, eye.transmittance, eye.linear, rise, body.radius) +
      skyGroundLight(groundLight, eye.linear, rise));
  }
  return eye.planet.ground / skyPi * lux;
}
