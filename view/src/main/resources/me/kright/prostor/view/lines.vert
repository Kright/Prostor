// gives: void main()
// takes: line_seen, signal
layout(push_constant) uniform Push { LinesPush push; };
layout(location = 0) flat out LineSeen line;

const vec2 corners[6] = vec2[](vec2(0.0, -1.0), vec2(1.0, -1.0), vec2(1.0, 1.0), vec2(0.0, -1.0), vec2(1.0, 1.0), vec2(0.0, 1.0));

// above 0 on the side that is seen: before `near` and within a picture twice as wide and high, so no cut end is in sight
float inside(vec4 place, float near, int plane) {
  if (plane == 0) return place.w - near;
  vec2 sides = plane < 3 ? vec2(place.x, plane == 1 ? 1.0 : -1.0) : vec2(place.y, plane == 3 ? 1.0 : -1.0);
  return 2.0 * place.w - sides.x * sides.y;
}

// from the top left corner of the picture
vec2 pixelOf(vec4 place) {
  return vec2(push.x, push.y) + 0.5 * vec2(push.width, push.height) * vec2(1.0 + place.x / place.w, 1.0 - place.y / place.w);
}

void main() {
  GpuLine added = push.lines.at[gl_VertexIndex / 6];
  GpuView view = push.views.at[gl_ViewIndex];
  vec4 from = view.clip * vec4(added.from, 1.0);
  vec4 to = view.clip * vec4(added.to, 1.0);
  bool isSeen = true;
  for (int plane = 0; plane < 5; plane++) {
    float ofFrom = inside(from, view.near, plane);
    float ofTo = inside(to, view.near, plane);
    if (ofFrom < 0.0 && ofTo < 0.0) isSeen = false;
    else if (ofFrom < 0.0) from = mix(from, to, ofFrom / (ofFrom - ofTo));
    else if (ofTo < 0.0) to = mix(to, from, ofTo / (ofTo - ofFrom));
  }

  // one thinner than a pixel is a fainter one
  vec4 color = unpackUnorm4x8(added.rgba);
  vec3 light = fromSrgb(color.rgb);
  float alpha = color.a * push.share * min(added.width, 1.0);
  line.from = pixelOf(from);
  line.to = pixelOf(to);
  line.color = vec4(light * lineWhite, 1.0) * alpha;
  line.reach = 0.5 * max(added.width, 1.0);

  // a rectangle with a pixel to spare around it
  vec2 corner = corners[gl_VertexIndex % 6];
  float pixels = length(line.to - line.from);
  vec2 along = pixels > 1e-3 ? (line.to - line.from) / pixels : vec2(1.0, 0.0);
  float beyond = line.reach + 1.0;
  float share = mix(-beyond, pixels + beyond, corner.x) / max(pixels, beyond);
  float depth = (mix(from.z / from.w, to.z / to.w, clamp(share, -1.0, 2.0)) + view.far) * (1.0 + lineNearer * view.shift) - view.far;
  vec2 pixel = (corner.x == 0.0 ? line.from : line.to) + along * (corner.x * 2.0 - 1.0) * beyond + vec2(-along.y, along.x) * corner.y * beyond;
  vec2 place = 2.0 * (pixel - vec2(push.x, push.y)) / vec2(push.width, push.height) - 1.0;
  gl_Position = isSeen ? vec4(place.x, -place.y, clamp(depth, 0.0, 1.0), 1.0) : vec4(2.0, 2.0, 2.0, 1.0);
}
