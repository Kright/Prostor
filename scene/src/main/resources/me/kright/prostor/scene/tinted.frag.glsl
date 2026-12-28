// gives: void main()
// takes: environment, light, lit, material_row, material_type, passed_in, scene_push, surface, surface_light, surface_point, views
layout(location = 0, index = 0) out vec4 color;   // as that of `blended.frag`; why they share no code: DESIGN.md
layout(location = 0, index = 1) out vec4 taken;   // of what lies behind, by channel; a: the mean of them

void main() {
  GpuView view = push.views.at[gl_ViewIndex];
  SurfacePoint at = surfacePoint(view);
  MaterialRow row = push.materials.at[passed.material];
  Surface s = surfaceOf(at, row);
  s.diffuseTransmission = 0.0;
  float opacity = isBlended(row) ? s.alpha : isCutOut(row) ? coverageOf(s.alpha, row.threshold) : 1.0;
  Lit own = lit(s, at);
  taken = opacity * (1.0 - own.behind * vec4(tintOf(s), 1.0));
  // the air before what lies behind is in its colour already
  vec3 air;
  vec3 share = airShare(push.sky, wayBegins(view, at.place), at.place, air);
  vec3 nits = opacity * own.nits * share + taken.rgb * air;
  color = vec4(toFrame(nits, view.scale), taken.a);
}
