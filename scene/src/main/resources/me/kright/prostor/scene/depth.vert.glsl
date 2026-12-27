// gives: void main()
// takes: drawn_object, owned_out, position, scene_push, vertex_position
invariant gl_Position;

void main() {
  GpuView view = push.views.at[gl_ViewIndex];
  DrawnObject drawn = push.drawn.at[placeOf(gl_InstanceIndex)];
  ObjectPlace stand = push.places.at[objectOf(drawn)];
  vec3 place = scenePosition(stand, positionOf(push.positions.at[gl_VertexIndex]), view.origin);
  gl_Position = view.clip * vec4(place, 1.0);
  passOwnedSamples(drawn);
}
