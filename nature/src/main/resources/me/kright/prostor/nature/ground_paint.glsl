// gives: Surface groundSurface(SurfacePoint at, MaterialRow row, GroundPaint own); Surface groundMixed(Surface land, Surface other, float share)
// takes: surface, nature_ground, nature_kinds, nature_pictures, nature_asphalt
// Each kind of ground has a picture of what is near the eye, taken at two sizes and turned, so that no square of it is seen; far off, where a picture is one colour, it is not
// read. Noise of 100 m and of 1 km bends the borders and the colours.

struct Stone {
  float tone;     // times the colour
  float height;
  vec3 lean;
};

// The picture of rock at three sizes, for near and for mountains. alongU, alongV: how it lies in the world; share: how much of the stone it is
void addStone(inout Stone stone, float share, GroundPaint own, vec2 p, mat2 slopes, vec3 alongU, vec3 alongV) {
  vec4 near = pictureOf(own.rockMap, p, slopes, 5.1);
  vec4 wide = own.isPlain != 0 ? noPicture : pictureOf(own.rockMap, p, slopes, 31.0);
  vec4 huge = pictureOf(own.rockMap, p, slopes, 230.0);
  vec2 lean = near.xy - 0.5 + 0.8 * (wide.xy - 0.5) + 0.9 * (huge.xy - 0.5);
  stone.tone += share * (0.15 + 0.75 * near.a + 0.45 * wide.a + 0.5 * smoothstep(0.25, 0.75, huge.a));
  stone.height += share * (0.4 + 0.6 * (near.b - 0.4) + 1.0 * (huge.b - 0.4));
  stone.lean += share * (alongU * lean.x + alongV * lean.y);
}

// share: 0 to 1, how much of the other one is seen
Surface groundMixed(Surface land, Surface other, float share) {
  other.color = mix(land.color, other.color, share);
  other.evenNormal = normalize(mix(land.evenNormal, other.evenNormal == vec3(0.0) ? other.normal : other.evenNormal, share));
  other.normal = normalize(mix(land.normal, other.normal, share));
  other.metallic *= share;
  other.emission *= share;
  other.roughness = mix(land.roughness, other.roughness, share);
  other.diffuseRoughness = mix(land.diffuseRoughness, other.diffuseRoughness, share);
  other.specular = mix(land.specular, other.specular, share);
  other.occlusion = mix(land.occlusion, other.occlusion, share);
  return other;
}

// Crowns that are no longer drawn, over a slope: its normal is not that of anything, it leans so that the sun gives as much as to crowns, which shade each other and are bright from the side of the sun.
Surface woodFromAfar(Surface s, vec3 crowns, vec3 up, vec3 toEye, float openness) {
  vec3 sun = push.lightCount > 0 ? push.lights.at[0].towards : up;
  float high = dot(up, sun);
  float lit = max(high, 0.0) / (max(high, 0.0) + 1.2 * max(dot(up, toEye), 0.02)) * (0.17 + 0.66 * max(dot(sun, toEye), 0.0));
  // leaves in the pictures of trees are darker than those of the kind, and most of that is taken from green
  s.color = vec3(0.71, 0.58, 0.68) * crowns;
  s.normal = lit * sun + sqrt(1.0 - lit * lit) * normalize(up - high * sun + vec3(1e-5, 0.0, 0.0));
  s.roughness = 0.9;
  s.diffuseRoughness = 0.0;
  s.specular = 0.0;
  s.occlusion = 0.45 * openness;
  return s;
}

// What the land looks like at a place, by x and z and the height; not in a branch, for it asks how they change from pixel to pixel.
Surface groundSurface(SurfacePoint at, MaterialRow row, GroundPaint own) {
  GroundViewAt view = own.view;
  vec2 p = vec2(at.origin.xz) + at.place.xz;
  float height = float(at.origin.y) + at.place.y;
  mat2 slopes = mat2(dFdx(at.place.xz), dFdy(at.place.xz));
  vec2 heightSlopes = vec2(dFdx(at.place.y), dFdy(at.place.y));
  mat2 aside = mat2(turnedAside(slopes[0]), turnedAside(slopes[1]));
  vec2 q = turnedAside(p);

  float away = groundDistance(view, p);
  bool isPlain = own.isPlain != 0;
  int level = groundLevel(view, away);
  float slide = groundSlide(view, away, level);
  vec4 look = groundWindow(view.at[0].looks, p, level);
  vec4 mark = groundWindow(view.at[0].marks, p, level);
  if (slide > 0.0 && !isPlain) {
    look = mix(look, groundWindow(view.at[0].looks, p, level + 1), slide);
    mark = mix(mark, groundWindow(view.at[0].marks, p, level + 1), slide);
  }
  float texel = groundTexel(level) * (1.0 + slide);
  float pixel = max(texel, max(length(slopes[0]), length(slopes[1])));
  vec3 up = upFrom(look.xy);
  // what light crowns leave to the ground is as if there were fewer
  float cover = shadeAt(view, p, mark.r);
  float water = view.at[0].water;

  GroundNoise noise = groundNoise(own.noise, p, isPlain);
  vec3 wide = noise.wide, middle = noise.middle, fine = noise.fine;
  float rough = middle.g - 0.5;

  vec4 turf = pictureOf(own.turfMap, p, slopes, 2.1);
  vec4 turfWide = isPlain ? noPicture : pictureOf(own.turfMap, q, aside, 7.3);
  bool isNearRoad = look.z < 3.5 + pixel;
  vec4 soil = isNearRoad || cover > 0.2 ? pictureOf(own.soilMap, q, aside, 2.6) : noPicture;
  soil.xy = 0.5 + turnedBack(soil.xy - 0.5);

  // turf, and litter under crowns
  vec3 meadow = meadowColor(own.grass, own.dryGrass, noise, cover) * (0.4 + 0.75 * turf.a + 0.45 * turfWide.a);
  // among blades less light gets down to it
  float grassEnd = view.at[0].grassEnd;
  if (grassEnd > 0.0) meadow *= 1.0 - 0.45 * smoothstep(0.0, 1.5, look.z) * (1.0 - smoothstep(0.05, 0.5, length(vec3(p.x - view.at[0].eyeX, view.at[0].lift, p.y - view.at[0].eyeZ)) / grassEnd));
  float isLitter = litterShare(up.y, noise, cover, turf.b);
  float isHeath = heathShare(height, own.heathFrom, noise);
  vec3 heath = heathColor(own.heath, noise) * (0.4 + 1.1 * turf.a);
  // dark where it is wet, and moss in spots
  vec3 litter = own.litter * (0.30 + 0.75 * soil.a) * mix(0.65, 1.1, smoothstep(0.3, 0.7, middle.b));
  litter = mix(litter, own.grass * (0.25 + 0.7 * soil.a), 0.75 * smoothstep(0.52, 0.70, 0.7 * middle.r + 0.3 * fine.b));
  vec3 color = mix(mix(meadow, litter, isLitter), heath, isHeath);
  // how it leans from its normal, and how high it stands among what is around: hollows are darker
  vec3 lean = levelLean(mix(turf.xy, soil.xy, isLitter));
  float deep = mix(turf.b, soil.b, isLitter);

  // what grows glances nothing off, however low the sun: its blades stand on end
  float isGrown = 1.0;
  float isRock = 0.0;
  float bare = bareness(up.y, own.rockUnder, noise);
  if (bare > 0.1 || height > own.snowFrom - 120.0) {
    // from above and from two sides, each where the ground faces it: two of them only near a border
    vec3 shares = up * up * up;
    shares = max(shares * shares / dot(shares, shares) - 0.1, 0.0);
    if (isPlain) shares = step(max(shares.yzx, shares.zxy), shares) * step(0.001, shares);
    shares /= max(shares.x + shares.y + shares.z, 0.001);
    Stone stone = Stone(0.0, 0.0, vec3(0.0));
    if (shares.y > 0.0) addStone(stone, shares.y, own, p, slopes, vec3(1.0, 0.0, 0.0), vec3(0.0, 0.0, 1.0));
    if (shares.z > 0.0) addStone(stone, shares.z, own, vec2(p.x, -height), mat2(slopes[0].x, -heightSlopes.x, slopes[1].x, -heightSlopes.y), vec3(1.0, 0.0, 0.0), vec3(0.0, -1.0, 0.0));
    if (shares.x > 0.0) addStone(stone, shares.x, own, vec2(p.y, -height), mat2(slopes[0].y, -heightSlopes.x, slopes[1].y, -heightSlopes.y), vec3(0.0, 0.0, 1.0), vec3(0.0, -1.0, 0.0));
    vec3 bared = mix(own.rock * stone.tone, own.dryGrass * 0.7, 0.35 * smoothstep(0.55, 0.8, middle.r) * smoothstep(0.5, 0.8, up.y));
    isRock = smoothstep(0.35, 0.65, bare + 0.8 * (stone.height - 0.4));
    color = mix(color, bared, isRock);
    deep = mix(deep, stone.height, isRock);
    lean = mix(lean, stone.lean, isRock);
    float isSnow = smoothstep(0.0, 1.0, (height - own.snowFrom + 60.0 * rough + 40.0 * (wide.g - 0.5)) / 40.0 + 2.0 * (up.y - 0.80) + 0.5 * (stone.height - 0.4)) * smoothstep(0.62, 0.76, up.y);
    color = mix(color, own.snow, isSnow);
    isGrown = (1.0 - isRock) * (1.0 - isSnow);
    lean *= 1.0 - 0.8 * isSnow;
  }

  if (height < water + own.sandTo + 1.5) {
    vec4 sand = pictureOf(own.sandMap, p, slopes, 3.7);
    float isSand = smoothstep(0.35, 0.65, (water + own.sandTo - height - 1.4 * rough) / 0.6 + 0.8 * (sand.b - turf.b));
    color = mix(color, own.sand * (0.8 + 0.4 * sand.a), isSand);
    deep = mix(deep, sand.b, isSand);
    isGrown *= 1.0 - isSand;
    lean = mix(lean, levelLean(sand.xy), isSand);
  }

  // its rows are seen as streaks where a pixel is some metres long
  float isFineSeen = 1.0 - smoothstep(1.0, 5.0, max(length(slopes[0]), length(slopes[1])));
  lean += 0.12 * levelLean(fine.rg) * isFineSeen;
  float roughness = 0.95;
  float relief = 1.5;

  if (isNearRoad) {
    ivec3 nearest = ivec3(ivec2(round(p / groundTexel(level))) & (groundSide - 1), level);
    vec4 ofRoad = texelFetch(sampler2DArray(arrays[view.at[0].looks], samplers[push.repeating]), nearest, 0);
    // both are told within 1/64 m, so their difference is off by a step here and there
    float half_ = round((abs(ofRoad.w) - ofRoad.z) * 16.0) / 16.0;
    int paint = int(round(texelFetch(sampler2DArray(arrays[view.at[0].marks], samplers[push.repeating]), nearest, 0).a * 255.0));
    float across = abs(look.w);
    bool isPaved = paint >= roadAsphalt;
    float ragged = isPaved ? 0.12 * (fine.g - 0.5) : 0.9 * (fine.g - 0.5) + 0.5 * (turf.b - 0.45);
    // at the end of a road its distance ends it, else its middle, which stays a line where a texel is wider than the road
    float isRoad = min(stripShare(across + ragged, half_, pixel), clamp((0.55 * pixel - look.z - ragged) / (0.05 * pixel) , 0.0, 1.0));
    float isFine = 1.0 - smoothstep(1.5, 4.0, pixel);
    if (isPaved) {
      float isGravel = stripShare(across + 1.2 * (fine.g - 0.5), half_ + 0.8, max(pixel, 0.4)) * step(look.z, 2.0 + pixel);
      color = mix(color, own.rock * (0.45 + 1.1 * soil.a), isGravel);
      deep = mix(deep, soil.b, isGravel);
      isGrown *= 1.0 - isGravel;
      lean = mix(lean, levelLean(soil.xy), isGravel);
      float lineWidth = paint == roadLined ? max(length(vec2(dFdx(look.w), dFdy(look.w))), 0.004) : 0.0;
      vec3 asphalt = asphaltColor(own.asphalt, soil, noise, across, half_, lineWidth, isFine);
      color = mix(color, asphalt, isRoad);
      deep = mix(deep, 0.5, isRoad);
      lean = mix(lean, 0.15 * levelLean(soil.xy), isRoad);
      roughness = mix(roughness, asphaltRoughness, isRoad);
      relief = mix(relief, asphaltRelief, isRoad);
      isGrown *= 1.0 - isRoad;
    } else {
      float rut = paint == roadRuts ? exp(-pow((across - roadRut) / 0.34, 2.0)) * isFine : 0.0;
      float grown = paint == roadRuts ? (1.0 - smoothstep(0.15, 0.50, across + 0.5 * (turf.b - 0.5) + 0.4 * (fine.g - 0.5))) * smoothstep(0.35, 0.55, middle.r + 0.3) * isFine : 0.0;
      vec3 dirt = own.dirt * (0.55 + 0.9 * soil.a) * mix(1.0, 0.72, rut) * mix(0.8, 1.15, middle.g);
      isRoad *= 1.0 - 0.85 * grown;
      color = mix(color * mix(0.75, 1.0, smoothstep(0.0, 1.5, look.z)), dirt, isRoad);
      deep = mix(deep, soil.b, isRoad);
      lean = mix(lean, (1.0 - 0.5 * rut) * levelLean(soil.xy), isRoad);
      relief = mix(relief, 0.9, isRoad);
      isGrown *= 1.0 - isRoad;
    }
  }

  float isWet = wetness(height - water, rough);

  Surface s = standardSurface(at, row);
  s.color = color * mix(1.0, 0.45, isWet);
  s.roughness = mix(roughness, 0.35, isWet);
  s.diffuseRoughness = float(own.diffuseRoughness) / 255.0 * (1.0 - isWet);
  s.normal = normalize(up + relief * lean);
  s.evenNormal = up;
  s.specular *= 1.0 - 0.9 * isGrown * (1.0 - isWet);
  s.occlusion = mark.g * skyAtFoot(cover) * mix(0.70, 1.0, smoothstep(0.05, 0.6, deep));
  float woodsEnd = view.at[0].woodsEnd;
  if (woodsEnd > 0.0) {
    float isWood = isGrown * smoothstep(0.3, 0.6, mark.r + 0.8 * (fine.g - 0.5)) * smoothstep(0.15, 0.6, length(p - vec2(view.at[0].eyeX, view.at[0].eyeZ)) / woodsEnd);
    if (isWood > 0.0) {
      vec4 crowns = crownsAt(view, p);
      vec3 color = crowns.rgb * (1.0 + 1.2 * rough + 1.4 * (fine.g - 0.5) * isFineSeen);
      s = groundMixed(s, woodFromAfar(s, color, up, at.toEye, mark.g), isWood * smoothstep(0.0, 0.5, crowns.a));
    }
  }
  return s;
}
