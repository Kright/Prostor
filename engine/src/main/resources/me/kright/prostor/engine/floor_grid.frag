// gives: void main()
// takes: signal, table
#extension GL_EXT_samplerless_texture_functions : require
layout(push_constant) uniform Push { FloorGridPush push; };
layout(location = 0) out vec4 shown;

const vec3 lineColor = vec3(1.0);
const vec3 axisXColor = vec3(0.90, 0.22, 0.25);
const vec3 axisZColor = vec3(0.22, 0.45, 0.95);
const float axisShare = 0.85;
// a line has a dark edge, a pixel wide, by which it is seen on what is as light as itself; of its strength
const float edgeShare = 0.25;
// how much of a line is seen on what lies in the floor itself: the top of a lawn at y = 0
const float lyingShare = 0.65;
// pixels between two lines: with fewer there are none, with more they are as strong as they get
const float fewestPixels = 5.0;
const float enoughPixels = 40.0;

vec3 onFloor(vec2 pixel) {
  vec2 from = pixel - vec2(push.floor.middleX, push.floor.middleY);
  return push.floor.middle + from.x * push.floor.across + from.y * push.floor.down;
}

vec2 depthPerPixel() {
  return push.floor.depthPer * vec2(push.floor.across.z, push.floor.down.z);
}

float depthOfFloor(vec2 pixel) {
  return push.floor.depthMiddle + dot(pixel - vec2(push.floor.middleX, push.floor.middleY), depthPerPixel());
}

// the share of a pixel that a line of this width covers, by the pixels between them
vec2 covered(vec2 pixels, float wide) {
  return clamp(0.5 * wide + 0.5 - pixels, 0.0, 1.0);
}

// how strong lines are that go so many metres one after another
vec2 strength(float stepMetres, vec2 pixelMetres) {
  return smoothstep(fewestPixels, enoughPixels, stepMetres / pixelMetres);
}

// of the lines at every step along x and along z: what they cover, and with their edges
vec2 lines(vec2 metres, float stepMetres, vec2 pixelMetres) {
  vec2 pixels = abs(metres - stepMetres * round(metres / stepMetres)) / pixelMetres;
  vec2 strong = strength(stepMetres, pixelMetres);
  vec2 line = covered(pixels, push.wide) * strong;
  vec2 edged = covered(pixels, 3.0 * push.wide) * strong;
  return vec2(max(line.x, line.y), max(edged.x, edged.y));
}

// 1 where the floor is before all things, 0 where something stands before it
float seenAt(ivec2 texel) {
  float thing = texelFetch(arrays[push.depth], ivec3(texel, 0), 0).r;
  if (thing == 0.0) return 1.0;
  float floorDepth = depthOfFloor(vec2(texel) + 0.5);
  float metresPer = push.floor.away / (thing + push.floor.depthFar);
  float above = metresPer * (thing - floorDepth);
  // the last bits of both are not the same
  float over = push.floor.carpet + metresPer * 2e-7 * (thing + abs(floorDepth));
  // the depth of a pixel is that of its farthest sample, by which a thing is never higher than it is
  vec2 perPixel = depthPerPixel();
  float under = over + metresPer * 0.5 * (abs(perPixel.x) + abs(perPixel.y));
  return mix(1.0, lyingShare, smoothstep(-2.0 * under, -under, above)) * (1.0 - smoothstep(over, 2.0 * over, above));
}

// less beside what hides it: behind leaves there are more pixels with a hole than the holes are
float seen(ivec2 texel) {
  float here = seenAt(texel);
  if (here == 0.0) return 0.0;
  ivec2 last = textureSize(arrays[push.depth], 0).xy - 1;
  float beside = 0.0;
  for (int i = 0; i < 4; i++) beside += seenAt(clamp(texel + ivec2(i < 2 ? 2 * i - 1 : 0, i < 2 ? 0 : 2 * i - 5), ivec2(0), last));
  return min(0.25 * beside, here);
}

// colours are multiplied by their share
vec4 over(vec4 below, vec3 code, float share) {
  return vec4(mix(below.rgb, pageSignal(push.signal, code, push.paper), share), mix(below.a, 1.0, share));
}

void main() {
  vec2 pixel = gl_FragCoord.xy * push.scale + vec2(push.x, push.y);
  // between the near plane and the far one, as all things are; behind the eye it is below 0 too
  float floorDepth = depthOfFloor(pixel);
  if (floorDepth <= 0.0 || floorDepth >= 1.0 - push.floor.depthFar) discard;
  vec3 at = onFloor(pixel);
  vec2 metres = at.xy / at.z;
  // exact, so there is no noise at the edges of blocks of pixels
  vec2 perX = (push.floor.across.xy - metres * push.floor.across.z) / at.z * push.scale;
  vec2 perY = (push.floor.down.xy - metres * push.floor.down.z) / at.z * push.scale;
  vec2 pixelMetres = sqrt(perX * perX + perY * perY);

  vec2 place = vec2(push.floor.axisX, push.floor.axisZ);
  vec2 onLines = metres + mod(place, 1000.0);
  vec2 line = max(0.35 * lines(onLines, 1.0, pixelMetres), max(0.55 * lines(onLines, 10.0, pixelMetres), 0.65 * lines(onLines, 100.0, pixelMetres)));
  // z is 0 along the axis x
  vec2 axes = covered(abs(metres + place) / pixelMetres, 1.5 * push.wide) * strength(1000.0, pixelMetres) * axisShare;

  // one over another: the dark edge, the line, the axis z, the axis x
  vec4 color = vec4(0.0, 0.0, 0.0, edgeShare * line.y);
  color = over(color, lineColor, line.x);
  color = over(color, axisZColor, axes.x);
  color = over(color, axisXColor, axes.y);
  if (color.a == 0.0) discard;
  shown = color * push.opacity * seen(ivec2(pixel));
}
