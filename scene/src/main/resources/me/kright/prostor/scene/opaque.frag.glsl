// gives: void main()
// takes: cover_owned, light, lit, material_type, of_thin, passed_in, scene_push, surface, surface_point, through_air, triangle_of, views
layout(location = 0) out vec4 color;

void main() {
  coverOwnedSamples();
  GpuView view = push.views.at[gl_ViewIndex];
  SurfacePoint at = surfacePoint(view);
  if (isOfThin) at = thinPoint(at, triangleOf(at));
  Surface s = surfaceOf(at, push.materials.at[passed.material]);
  s.transmission = 0.0;
  if (!isOfThin) s.diffuseTransmission = 0.0;
  color = vec4(toFrame(throughAir(push.sky, lit(s, at).nits, wayBegins(view, at.place), at.place), view.scale), 1.0);
}
