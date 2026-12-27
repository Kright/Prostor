// gives: vec3 triangleOf(SurfacePoint at)
// takes: surface

// the normal of the triangle itself, towards the eye; that of the surface where a pixel has no size
vec3 triangleOf(SurfacePoint at) {
  vec3 across = cross(dFdx(at.place), dFdy(at.place));
  float size = length(across);
  if (!(size > 0.0)) return at.normal;
  return across * ((dot(across, at.toEye) < 0.0 ? -1.0 : 1.0) / size);
}
