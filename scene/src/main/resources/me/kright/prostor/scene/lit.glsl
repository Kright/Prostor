// gives: struct Lit; Lit lit(Surface s, SurfacePoint at)
// takes: brdf, environment, passed_in, reflections, scene_push, surface, surface_light, triangle_of

// cd/m2 before the air; behind: the share of what lies behind that is seen through
struct Lit { vec3 nits; float behind; };

Lit lit(Surface s, SurfacePoint at) {
  float roughness = widenedRoughness(s.roughness, dFdx(at.normal), dFdy(at.normal));
  float behind;
  Reflector r = surfaceReflector(s, at, roughness, behind);
  vec3 triangle = triangleOf(at);
  vec3 mirrored = r.facets > 0.0 ? mirroredLight(s, at, r, triangle, roughness) : vec3(0.0);
  if (seesLights && s.polished) {
    s = pictured(s, mirrored);
    r = surfaceReflector(s, at, s.roughness, behind);
    mirrored = skyRadiance(push.sky, at.place, reflect(-at.toEye, s.normal), s.roughness);
  }
  vec3 nits = surfaceLight(s, r, mirrored, at.place, triangle, dFdx(at.place), dFdy(at.place));
  return Lit(nits + passed.emission * s.emission, behind);
}
