// gives: SurfacePoint surfacePoint(GpuView view); float coverageOf(float alpha, float threshold)
// takes: passed_in, surface
SurfacePoint surfacePoint(GpuView view) {
  float side = gl_FrontFacing ? 1.0 : -1.0;
  SurfacePoint at;
  at.place = passed.place;
  at.normal = side * normalize(passed.normal);
  at.tangent = side * vec4(normalize(passed.tangent.xyz), passed.tangent.w);
  at.uv = passed.uv;
  at.color = passed.color;
  at.toEye = normalize(view.eye - passed.place);
  at.origin = view.origin;
  at.front = gl_FrontFacing;
  return at;
}

// the share of a pixel that a cut-out takes: its edge is one pixel wide at any distance
float coverageOf(float alpha, float threshold) {
  float change = fwidth(alpha);
  return change > 0.0 ? clamp((alpha - threshold) / change + 0.5, 0.0, 1.0) : step(threshold, alpha);
}
