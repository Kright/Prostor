// gives: void main()
// takes: drawn_object, lighting, material_type, object_extra, owned_out, passed_out, places, position, scene_push, vertex_color, vertex_point, vertex_position, vertex_surface
invariant gl_Position;

void main() {
  GpuView view = push.views.at[gl_ViewIndex];
  DrawnObject drawn = push.drawn.at[placeOf(gl_InstanceIndex)];
  int object = objectOf(drawn);
  ObjectPlace stand = push.places.at[object];
  ObjectExtra extra = push.extras.at[object];
  VertexSurface vertex = push.surfaces.at[gl_VertexIndex];
  vec4 tangent = tangentOf(vertex);

  VertexPoint at;
  at.place = scenePosition(stand, positionOf(push.positions.at[gl_VertexIndex]), view.origin);
  at.normal = turned(stand.rotor, normalOf(vertex));
  at.uv = uvOf(vertex);
  at.color = hasColors(extra) ? colorOf(push.colors.at[gl_VertexIndex + extra.colors]) : vec4(1.0);
  at.origin = view.origin;
  at.object = object;

  passed.place = movedPlace(at, push.materials.at[stand.material]);
  passed.normal = at.normal;
  passed.tangent = vec4(turned(stand.rotor, tangent.xyz), tangent.w);
  passed.uv = at.uv;
  passed.color = at.color;
  passed.material = stand.material;
  passed.emission = vec3(extra.emission);
  if (extra.lens >= 0) passed.emission *= lensGlow(push.light, extra.lens, view) / max(push.materials.at[stand.material].emission, 1e-6);
  gl_Position = view.clip * vec4(passed.place, 1.0);
  passOwnedSamples(drawn);
}
