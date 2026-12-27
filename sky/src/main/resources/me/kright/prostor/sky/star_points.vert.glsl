// gives: void main()
// takes: air_bend, environment, light, places, points, star_points_push, star_twinkle, views
layout(location = 0) flat out vec2 middle;
layout(location = 1) flat out vec3 stored;

void main() {
  gl_Position = pointNowhere;                                   // until it is known to be seen
  middle = vec2(0.0);
  stored = vec3(0.0);

  int number = gl_VertexIndex / 6;
  SkyStar star = push.stars.at[number];
  GpuView view = push.views.at[gl_ViewIndex];
  vec3 stands = turned(push.toWorld, star.towards);
  vec3 direction = airBent(push.bend, stands);
  vec4 clip = view.clip * vec4(direction, 0.0);
  vec4 rectangle = vec4(push.rectangle);
  if (!isPointSeen(rectangle, clip, middle)) return;

  // on the middle of a pixel, which has all of it then
  if (push.flows == 0) middle = floor(middle) + 0.5;
  vec3 lux = star.light * starShare(push.sky, view.eye + view.begins / clip.w * direction, direction);
  if (lux == vec3(0.0)) return;
  if (push.twinkle > 0.0) {
    float swing = push.twinkle * twinkleSwing(push.bend, max(push.bend.height + view.eye.y, 0.0), direction.y);
    lux *= starTwinkle(swing, distance(stands, direction), number, push.time);
  }
  stored = toFrame(lux / pixelAngle(view, direction), view.scale);
  // as far as the sky, so all that stands hides it
  gl_Position = vec4(pointCorner(rectangle, middle, gl_VertexIndex % 6), 0.0, 1.0);
}
