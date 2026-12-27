// gives: vec3 lensGlow(uvec2 light, int lens, GpuView view)
// takes: candela, lamp_lens, lamp_list, places, views
// cd/m2 towards the eye of the lens of the lamp of that number and of all that share it, less what their points give
vec3 lensGlow(uvec2 light, int lens, GpuView view) {
  LampList list = lampListAt(light);
  if (lens >= list.count) return vec3(0.0);

  LampRow lamp = list.lamps.at[lens];
  vec3 toEye = view.eye - nearOrigin(lamp.metres, lamp.inside, view.origin);
  float metres = length(toEye);
  vec3 direction = toEye / max(metres, 1e-9);
  float area = lensArea(lamp, direction);
  if (area <= 0.0) return vec3(0.0);
  float share = pointShare(area, metres, pixelAngle(view, toEye), list.lampPixels);
  vec3 cd = candela(lamp, direction, 0.0);
  if (list.areLensesShared != 0) {
    for (int next = list.nextInLens.at[lens]; next >= 0; next = list.nextInLens.at[next]) cd += candela(list.lamps.at[next], direction, 0.0);
  }
  return cd * ((1.0 - share) / area);
}
