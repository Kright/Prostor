// gives: void main()
// takes: environment, light, lit, material_row, material_type, passed_in, scene_push, surface, surface_point, views
layout(location = 0) out vec4 color;    // multiplied by its alpha, but for what is mirrored

void main() {
  GpuView view = push.views.at[gl_ViewIndex];
  SurfacePoint at = surfacePoint(view);
  MaterialRow row = push.materials.at[passed.material];
  Surface s = surfaceOf(at, row);
  s.diffuseTransmission = 0.0;
  float opacity = isBlended(row) ? s.alpha : isCutOut(row) ? coverageOf(s.alpha, row.threshold) : 1.0;
  Lit own = lit(s, at);
  float alpha = opacity * (1.0 - own.behind);
  // the air before what lies behind is in its colour already
  vec3 air;
  vec3 share = airShare(push.sky, wayBegins(view, at.place), at.place, air);
  vec3 nits = opacity * own.nits * share + alpha * air;
  color = vec4(toFrame(nits, view.scale), alpha);
}
