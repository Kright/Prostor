// gives: float groundDistance(GroundViewAt view, vec2 p); int groundLevel(GroundViewAt view, float far); float groundSlide(GroundViewAt view, float far, int level)
// gives: float groundTexel(int level); float heightOfTexel(GroundViewAt view, ivec2 texel, int level); vec4 groundWindow(int images, vec2 p, int level)
// gives: float heightAt(GroundViewAt view, vec2 p); vec3 normalAt(GroundViewAt view, vec2 p); float fromRoad(GroundViewAt view, vec2 p); float coverAt(GroundViewAt view, vec2 p)
// gives: vec4 crownsAt(GroundViewAt view, vec2 p); float shadeAt(GroundViewAt view, vec2 p, float cover)
// gives: float plotAlpha(GroundViewAt view, vec2 p); float fromPlot(vec4 mark, int level)
// takes: scene_push, sampling
// p: x and z in the world, metres

// from the eye, along x or z or up, whichever is more
float groundDistance(GroundViewAt view, vec2 p) {
  vec2 away = abs(p - vec2(view.at[0].eyeX, view.at[0].eyeZ));
  return max(max(away.x, away.y), view.at[0].lift);
}

// the finest that is drawn so far away
int groundLevel(GroundViewAt view, float far) {
  int level = clamp(int(ceil(log2(max(far, 1e-3) / groundReach))), 0, groundLevels - 1);
  while (level < groundLevels - 1 && far >= view.at[0].reaches[level]) level++;
  return level;
}

// 0 to 1 as its cells go over into those of the next one
float groundSlide(GroundViewAt view, float far, int level) {
  if (level == groundLevels - 1) return 0.0;
  return clamp((far / max(view.at[0].reaches[level], 1e-3) - groundSlides) / (groundSlid - groundSlides), 0.0, 1.0);
}

float groundTexel(int level) { return groundFinest * float(1 << level); }

float heightOfTexel(GroundViewAt view, ivec2 texel, int level) {
  return texelFetch(sampler2DArray(arrays[view.at[0].heights], samplers[push.repeating]), ivec3(texel & (groundSide - 1), level), 0).r;
}

vec4 groundWindow(int images, vec2 p, int level) {
  return textureLod(sampler2DArray(arrays[images], samplers[push.repeating]), vec3((p / groundTexel(level) + 0.5) / float(groundSide), float(level)), 0.0);
}

// of the triangle of a patch of this level
float heightOfCell(GroundViewAt view, vec2 p, int level) {
  vec2 at = p / (2.0 * groundTexel(level));
  vec2 corner = floor(at);
  vec2 f = at - corner;
  ivec2 c = ivec2(corner) * 2;
  float near = heightOfTexel(view, c, level);
  float far = heightOfTexel(view, c + 2, level);
  return f.x > f.y ? mix(near, heightOfTexel(view, c + ivec2(2, 0), level), f.x) + (far - heightOfTexel(view, c + ivec2(2, 0), level)) * f.y
                   : mix(near, heightOfTexel(view, c + ivec2(0, 2), level), f.y) + (far - heightOfTexel(view, c + ivec2(0, 2), level)) * f.x;
}

// where the ground is drawn
float heightAt(GroundViewAt view, vec2 p) {
  float far = groundDistance(view, p);
  int level = groundLevel(view, far);
  float slide = groundSlide(view, far, level);
  float height = heightOfCell(view, p, level);
  return slide > 0.0 ? mix(height, heightOfCell(view, p, level + 1), slide) : height;
}

vec4 groundLook(GroundViewAt view, int images, vec2 p) {
  float far = groundDistance(view, p);
  int level = groundLevel(view, far);
  float slide = groundSlide(view, far, level);
  vec4 look = groundWindow(images, p, level);
  return slide > 0.0 ? mix(look, groundWindow(images, p, level + 1), slide) : look;
}

vec3 upFrom(vec2 lean) { return vec3(lean.x, sqrt(max(1.0 - dot(lean, lean), 0.0)), lean.y); }

vec3 normalAt(GroundViewAt view, vec2 p) { return upFrom(groundLook(view, view.at[0].looks, p).xy); }

// metres to the edge of the nearest road, below zero on it, 60 far from all
float fromRoad(GroundViewAt view, vec2 p) { return groundLook(view, view.at[0].looks, p).z; }

// 0 to 1, how much of the ground crowns hide
float coverAt(GroundViewAt view, vec2 p) { return groundLook(view, view.at[0].marks, p).r; }

// the colour of the crowns around a place, and the share of the light under a whole cover that they keep from the ground
vec4 crownsAt(GroundViewAt view, vec2 p) {
  int map = view.at[0].crownMap;
  if (map < 0) return vec4(view.at[0].crowns, 1.0);
  return textureLod(sampler2D(textures[map], samplers[push.repeating]), (p / crownTexel + 0.5) / crownSide, 0.0);
}

// A cover by the light that it keeps from the ground. Dear in the shader of a pixel, map or none: 5 % of the pass.
float shadeAt(GroundViewAt view, vec2 p, float cover) { return view.at[0].crownMap < 0 ? cover : cover * crownsAt(view, p).a; }

// Metres to the border of the nearest plot, below zero in it; told within two texels of the window that `mark` is of.
float fromPlot(vec4 mark, int level) { return (mark.b * 255.0 - 128.0) / 64.0 * groundTexel(level); }

// 0.5 where the ground ends before a plot: so far from it that a plot which is narrower than a texel has a hole too. Without a leap between two sizes, or pixels there lose samples
float plotAlpha(GroundViewAt view, vec2 p) {
  float far = groundDistance(view, p);
  int level = groundLevel(view, far);
  float slide = groundSlide(view, far, level);
  int next = min(level + 1, groundLevels - 1);
  // not in a branch: where only some pixels of four go into it, llvmpipe reads another value
  float metres = mix(fromPlot(groundWindow(view.at[0].marks, p, level), level), fromPlot(groundWindow(view.at[0].marks, p, next), next), slide);
  return 0.5 + metres / (groundTexel(level) * (1.0 + slide)) - plotGap;
}
