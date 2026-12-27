// gives: void main()
// takes: candela, environment, far_lamps_push, lamp_lens, light, places, points, views
layout(location = 0) flat out vec2 middle;
layout(location = 1) flat out vec3 stored;

void main() {
  gl_Position = pointNowhere;                                   // until it is known to be seen
  middle = vec2(0.0);
  stored = vec3(0.0);

  LampList list = push.lamps.at[0];
  LampRow lamp = list.lamps.at[gl_VertexIndex / 6];
  GpuView view = push.views.at[gl_ViewIndex];
  vec3 place = nearOrigin(lamp.metres, lamp.inside, view.origin);
  vec4 clip = view.clip * vec4(place, 1.0);
  vec4 rectangle = vec4(push.rectangle);
  if (lamp.lens == 0 || !isPointSeen(rectangle, clip, middle)) return;

  vec3 toLamp = place - view.eye;
  float metres = length(toLamp);
  vec3 direction = -toLamp / metres;
  float solidAngle = pixelAngle(view, toLamp);
  float share = pointShare(lensArea(lamp, direction), metres, solidAngle, list.lampPixels);
  if (share <= 0.0) return;

  vec3 nits = candela(lamp, direction, 0.0) * (share / (metres * metres * solidAngle));
  if (nits == vec3(0.0)) return;
  // what the air adds is in the picture already, before the thing behind the lamp
  vec3 added;
  nits *= airShare(push.sky, wayBegins(view, place), place, added);
  stored = toFrame(nits, view.scale);

  // before its own lens and what holds it
  float nearer = max(1.0 - (lensWidth(lamp) + 2.0 * metres * sqrt(solidAngle)) / metres, 0.1);
  gl_Position = vec4(pointCorner(rectangle, middle, gl_VertexIndex % 6), min((clip.z / clip.w + view.far) / nearer - view.far, 1.0), 1.0);
}
