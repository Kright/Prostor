// gives: vec2 trianglePixels()
#extension GL_EXT_fragment_shader_barycentric : require

// x: how many pixels the triangle takes, all of it; y: 1 if it goes behind the eye, and then it has no size
vec2 trianglePixels() {
  vec3 across = dFdx(gl_BaryCoordNoPerspEXT);
  vec3 down = dFdy(gl_BaryCoordNoPerspEXT);
  float pixels = 0.5 / max(abs(across.y * down.z - across.z * down.y), 1e-30);
  // of a corner behind the eye the two are of other signs
  bool isBehind = any(lessThan(gl_BaryCoordEXT * gl_BaryCoordNoPerspEXT, vec3(-1e-6)));
  return vec2(pixels, isBehind ? 1.0 : 0.0);
}
