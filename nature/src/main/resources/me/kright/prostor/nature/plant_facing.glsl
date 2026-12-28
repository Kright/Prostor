// gives: vec3 towardsViewer(vec3 place)
// takes: scene_push, views

// Where the pictures of far plants turn: to the eye, and to the sun or the lamp whose map of shadows is drawn, so their shadow is that of the plant.
vec3 towardsViewer(vec3 place) {
  GpuView view = push.views.at[gl_ViewIndex];
  if (view.near > 0.0) return normalize(view.eye - place);
  vec3 along = vec3(view.clip[0][2], view.clip[1][2], view.clip[2][2]);
  if (dot(along, along) < 1e-12) along = -vec3(view.clip[0][3], view.clip[1][3], view.clip[2][3]);
  return normalize(along);
}
