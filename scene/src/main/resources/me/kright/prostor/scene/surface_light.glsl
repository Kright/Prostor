// gives: Reflector surfaceReflector(Surface s, SurfacePoint at, float roughness, out float behind)
// gives: vec3 tintOf(Surface s)
// gives: vec3 surfaceLight(Surface s, Reflector r, vec3 mirrored, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY)
// takes: brdf, environment, lighting, scene_push, surface

// The light of a surface wherever it is seen, by a pixel or by a ray: nothing here asks for the pixels beside.

// behind: the share of what lies behind that is seen through
Reflector surfaceReflector(Surface s, SurfacePoint at, float roughness, out float behind) {
  Reflector r = reflectorOf(s.color, s.metallic, s.specular, roughness, s.normal, at.toEye);
  behind = s.transmission * dot(r.base, vec3(1.0 / 3.0));
  r.base *= 1.0 - s.transmission;
  r.baseOfLight *= 1.0 - s.transmission;
  // behind a pane is a cabin or a room, not the sky; lights still glint
  if (!at.front) {
    r.lobe *= 1.0 - s.transmission;
    r.bounces *= 1.0 - s.transmission;
  }
  r.evenNormal = s.evenNormal;
  r = withLightThrough(r, s.diffuseTransmission, s.diffuseTransmissionColor);
  return withRoughBase(r, s.diffuseRoughness);
}

// What a pane lets through is as its base, so by channel it is `behind` times this, whose mean is 1.
vec3 tintOf(Surface s) {
  return s.color / max(dot(s.color, vec3(1.0 / 3.0)), 1e-9);
}

// cd/m2 before the air, but for its own glow; mirrored: cd/m2 that come along the mirrored ray, the rest as `lampLight` takes it
vec3 surfaceLight(Surface s, Reflector r, vec3 mirrored, vec3 place, vec3 triangle, vec3 pixelX, vec3 pixelY) {
  vec3 nits = s.occlusion * reflectedSky(r, mirrored, skyIlluminance(push.sky, s.normal));
  if (letsThrough(r)) nits += s.occlusion * skyThrough(r, skyIlluminance(push.sky, -s.normal));
  for (int i = 0; i < push.lightCount; i++) {
    SceneLight light = push.lights.at[i];
    vec3 sent = light.illuminance * reflectedLight(r, light.towards);
    if (sent == vec3(0.0)) continue;

    if (i == 0) sent *= sunThrough(push.sky, place);
    nits += sunShare(push.light, i, place, litSide(r, triangle, light.towards)) * sent;
  }
  return nits + lampLight(push.light, r, place, triangle, pixelX, pixelY);
}
