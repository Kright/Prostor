// The colour, the normal and how open it is come from the movement, by vertex: a pixel of grass is dear by its light alone.
Surface surface(SurfacePoint at, MaterialRow row, GrassOwn own) {
  float open = at.color.a;
  at.color.a = 1.0;
  Surface s = standardSurface(at, row);
  s.occlusion = open;
  if (own.isCards == 0 && at.uv.x > 15.0) {
    vec2 inHead = vec2(at.uv.x - 10.0 * float(grassHead), at.uv.y);
    if (dot(inHead, inHead) < 0.12) s.color = vec3(0.55, 0.33, 0.02);
  }
  vec3 eye = vec3(own.frame.at[0].eyeX, own.frame.at[0].eyeY, own.frame.at[0].eyeZ);
  // the ground beyond lets no light through and glances none off
  float near = 1.0 - smoothstep(0.35, 0.95, distance(vec3(at.origin) + at.place, eye) / own.frame.at[0].end);
  s.diffuseTransmission *= near;
  s.specular *= near;
  // what goes through is not taken from the side that is lit: a meadow is as light as its ground
  s.color /= 1.0 - s.diffuseTransmission;
  return s;
}
