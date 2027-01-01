// The mesh lies as high as the water runs up a beach. Where it has not come to, the wet sand under it is painted as the ground paints its own, so the edge of the water goes to and fro and that of
// the mesh is not seen. A wave that gets finer than a pixel goes over from the normal into roughness: far water shines wide and does not flicker.

vec4 noiseOf(int map, vec2 p, mat2 slopes) {
  return textureGrad(sampler2D(textures[nonuniformEXT(imageOf(map))], samplers[nonuniformEXT(samplerOf(map))]), p, slopes[0], slopes[1]);
}

struct WaterShape {
  vec2 slope;    // of the waves that a pixel sees
  float rough;   // the mean of the square of the slope of all others
};

// groups: noise by which waves of over 8 m, of over 1 m and finer ones come in groups, else they are combed; near: x and z from the anchor of the phases; gust: the wind here by the mean one
WaterShape shapeOf(WaterFrameAt frame, vec2 near, mat2 slopes, float depth, float gust, mat3 groups) {
  WaterShape shape = WaterShape(vec2(0.0), frame.at[0].slopes);
  float pixel = min(length(slopes[0]), length(slopes[1]));
  for (int i = 0; i < frame.at[0].waveCount; i++) {
    vec2 k = vec2(frame.at[0].waves[4 * i], frame.at[0].waves[4 * i + 1]);
    float turns = length(k);
    if (turns * pixel > 2.8) break;                              // so are all that follow
    float seen = 1.0 - smoothstep(0.75, 2.8, length(vec2(dot(slopes[0], k), dot(slopes[1], k))));
    float steep = turns * frame.at[0].waves[4 * i + 3];
    // long ones feel the bottom
    float here = steep * clamp(1.0 + 3.5 * (groups[turns < 0.8 ? 0 : turns < 6.0 ? 1 : 2][i % 3] - 0.5), 0.0, 2.2) * smoothstep(0.05, 1.0, depth * turns) * mix(1.0, gust, smoothstep(0.5, 3.0, turns));
    shape.slope += k * (here / turns * seen * cos(dot(k, near) + frame.at[0].waves[4 * i + 2]));
    shape.rough += 0.5 * (here * here * (1.0 - seen * seen) - steep * steep);
  }
  shape.rough = max(shape.rough, frame.at[0].ripples) * mix(1.0, gust * gust, 0.6);
  return shape;
}

Surface surface(SurfacePoint at, MaterialRow row, WaterOwn own) {
  WaterFrameAt frame = own.frame;
  GroundViewAt ground = frame.at[0].ground;
  WindViewAt wind = frame.at[0].wind;
  float seconds = wind.at[0].seconds;
  float still = ground.at[0].water;
  vec2 p = vec2(at.origin.xz) + at.place.xz;
  vec2 near = vec2(at.origin.xz - ivec2(frame.at[0].anchorX, frame.at[0].anchorZ)) + at.place.xz;
  mat2 slopes = mat2(dFdx(at.place.xz), dFdy(at.place.xz));
  vec3 wide = sampled(own.noise, p / 1130.0).rgb;
  vec3 middle = sampled(own.noise, (turnedAside(p) + 110.0 * (wide.rg - 0.5)) / 97.0).rgb;
  vec2 bend = sampled(own.noise, p / 160.0).rg - 0.5;

  // beyond the drawn ground all is deep
  float inWindow = 1.0 - smoothstep(0.85, 0.98, groundDistance(ground, p) / ground.at[0].reaches[groundLevels - 1]);
  float bottom = still - 60.0;
  if (inWindow > 0.0) bottom = mix(bottom, heightAt(ground, p), inWindow);
  float level = still + frame.at[0].swash * sin(0.9 * seconds + 14.0 * bend.x + 25.0 * middle.g);
  float depth = level - bottom;

  vec2 mean = vec2(wind.at[0].x, wind.at[0].z);
  float gust = length(windAt(wind, p)) / max(length(mean), 0.1);
  gust = clamp(mix(gust, 0.35 + 1.3 * wide.g, 0.6), 0.3, 1.7);
  mat3 groups = mat3(sampled(own.noise, p / 410.0).rgb, sampled(own.noise, p / 47.0).rgb, sampled(own.noise, turnedAside(p) / 11.0).rgb);
  // no train is straight
  near += 4.0 * bend + 0.9 * (groups[1].rg - 0.5) + 0.2 * (groups[2].rg - 0.5);
  WaterShape shape = shapeOf(frame, near, slopes, max(depth, 0.0), gust, groups);

  // of slopes that are not seen one by one, those are seen that look at the eye
  float spread = 0.5 * shape.rough;
  vec2 lean = -shape.slope + normalize(at.toEye.xz + 1e-5) * spread / max(at.toEye.y, sqrt(spread));
  vec3 normal = normalize(vec3(lean.x, 1.0, lean.y));

  Surface s = standardSurface(at, row);
  s.normal = normal;
  s.roughness = sqrt(sqrt(shape.rough));
  float clear = frame.at[0].clear;
  float run = max(depth, 0.0) / clear;
  vec3 color = mix(frame.at[0].deep, frame.at[0].shallow, exp(-0.17 * run));

  if (run < 5.0) {
    // through the surface to the bottom, first through the air to the water that has drawn back
    vec3 down = refract(-at.toEye, normal, 0.75);
    vec2 aside = down.xz / min(down.y, -0.4) * -min(max(depth, 0.0), 3.0) - at.toEye.xz / max(at.toEye.y, 0.05) * (still + frame.at[0].swash - max(level, bottom));
    vec4 sand = pictureOf(own.sandMap, p + aside, slopes, 3.7);
    float over = bottom - still;
    float isWet = max(wetness(over, middle.g - 0.5), smoothstep(-0.03, 0.0, depth));
    vec3 bed = frame.at[0].sand * (0.8 + 0.4 * sand.a) * mix(1.0, 0.45, isWet);
    color = mix(color, bed * mix(1.0, 1.7, smoothstep(0.0, 0.3, run)), exp(-0.95 * run));

    float isUnder = smoothstep(0.0, 0.03, depth);
    if (isUnder < 1.0) {
      vec3 fine = noiseOf(own.noise, p / 13.0, slopes / 13.0).rgb;
      vec3 up = normalAt(ground, p);
      vec3 dry = normalize(up + 1.5 * (levelLean(sand.xy) + 0.12 * levelLean(fine.rg) * (1.0 - smoothstep(1.0, 5.0, max(length(slopes[0]), length(slopes[1]))))));
      s.normal = normalize(mix(dry, normal, isUnder));
      s.evenNormal = normalize(mix(up, normal, isUnder));
      s.roughness = mix(mix(0.95, 0.35, isWet), s.roughness, isUnder);
      s.occlusion = mix(mix(0.70, 1.0, smoothstep(0.05, 0.6, sand.b)), 1.0, isUnder);
    }
    if (frame.at[0].foam > 0.0 && depth < 1.6) {
      vec2 drift = 0.02 * seconds * vec2(0.6, 0.35);
      float lace = noiseOf(own.noise, p / 23.0 + drift, slopes / 23.0).g + 0.6 * noiseOf(own.noise, p.yx / 7.0 - 1.7 * drift, slopes / 7.0).b;
      float foam = (1.0 - smoothstep(0.1, 1.3, depth)) * smoothstep(0.74, 1.0, lace);
      foam = max(foam, (1.0 - smoothstep(0.02, 0.10, depth)) * smoothstep(0.55, 0.85, lace)) * smoothstep(-0.005, 0.01, depth) * min(frame.at[0].foam, 1.0);
      color = mix(color, vec3(0.75), foam);
      s.roughness = mix(s.roughness, 0.9, foam);
    }
  }
  s.color = color;
  LevelViewAt views = frame.at[0].level;
  vec4 shore = levelMirrored(views, at.place, at.toEye, normalize(vec3(-shape.slope.x, 1.0, -shape.slope.y)), sqrt(shape.rough));
  if (shore.a > 0.0) {
    float mirrors = reflectorOf(color, 0.0, s.specular, s.roughness, s.normal, at.toEye).lobe.r;
    s.emission = mirrors * shore.rgb;
    s.color *= 1.0 - mirrors * shore.a;
    s.specular *= 1.0 - shore.a;
  }
  return s;
}
