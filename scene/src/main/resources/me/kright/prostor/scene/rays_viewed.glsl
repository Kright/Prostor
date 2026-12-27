// gives: vec4 raysViewed(uvec2 reflections, Surface s, SurfacePoint at)
// takes: brdf, reflections, surface, surface_light, triangle_of

// cd/m2 towards the eye of what rays have met, as `lit` has it, and how many were sent
vec4 raysViewed(uvec2 reflections, Surface s, SurfacePoint at) {
  float roughness = widenedRoughness(s.roughness, dFdx(at.normal), dFdy(at.normal));
  float behind, share;
  Reflector r = surfaceReflector(s, at, roughness, behind);
  vec3 met = raysMet(reflections, s, at, r, triangleOf(at), roughness, share);
  vec3 mirrored = s.polished ? s.metallic * s.color : s.occlusion * r.lobe;
  return vec4(share * mirrored * met, float(raysSent));
}
