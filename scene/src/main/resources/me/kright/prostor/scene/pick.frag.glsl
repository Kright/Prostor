// gives: void main()
// takes: material_row, material_type, passed_in, scene_pick, scene_push, surface_point, table, viewed_in
layout(location = 0) out vec4 picked;    // metres from the origin of the frame, then the object

void main() {
  int object = viewedObject();
  ScenePickData asked = scenePickAt(push.reflections);
  MaterialRow row = push.materials.at[passed.material];
  float alpha = surfaceOf(surfacePoint(push.views.at[gl_ViewIndex]), row).alpha;
  if (alpha < (isCutOut(row) ? row.threshold : isBlended(row) ? leastPickedAlpha : 0.0)) discard;
  if (isLeftOut(asked, object)) discard;
  for (int i = 0; i < asked.layer; i++) {
    if (objectOfTexel(texelFetch(sampler2D(textures[asked.before.at[i].texels], samplers[push.repeating]), ivec2(gl_FragCoord.xy), 0)) == object) discard;
  }
  picked = vec4(passed.place, texelOfObject(object));
}
