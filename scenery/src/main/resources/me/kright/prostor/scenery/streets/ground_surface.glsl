// What the ground is made of, by number in `uv.x`: stones, blades, stains, each by its place in the world. What is finer than a pixel goes over into its mean, so nothing flickers from above.

// 0 to 1, below 1
float hashOf(ivec2 cell) {
  uint h = uint(cell.x) * 374761393u + uint(cell.y) * 668265263u;
  h = (h ^ (h >> 13)) * 1274126177u;
  return float((h ^ (h >> 16)) & 0xffffu) / 65536.0;
}

vec2 aside(vec2 p) { return vec2(0.83 * p.x - 0.56 * p.y, 0.56 * p.x + 0.83 * p.y); }

// Noise of the world, 0 to 1, that repeats nowhere: `whole` metres and a `part` of one. GroundPattern has the same for the picture from afar.
float stripeAt(ivec2 whole, vec2 part, ivec2 size) {
  ivec2 cell = ivec2(floor(vec2(whole) / vec2(size)));
  vec2 q = clamp((vec2(whole - cell * size) + part) / vec2(size), 0.0, 1.0);
  q = q * q * (3.0 - 2.0 * q);
  ivec2 a = cell + ivec2(size.x, 0);
  return mix(mix(hashOf(a), hashOf(a + ivec2(1, 0)), q.x), mix(hashOf(a + ivec2(0, 1)), hashOf(a + ivec2(1, 1)), q.x), q.y);
}

float spotAt(ivec2 whole, vec2 part, int size) { return stripeAt(whole, part, ivec2(size)); }

float spotsAt(ivec2 whole, vec2 part, int wide, int small) { return 0.62 * spotAt(whole, part, wide) + 0.38 * spotAt(whole, part, small); }

// Stripes on a slope, as wide and as high as `size` tells, by the height and by the way along it: to the east or to the south, whichever it looks away from.
float slopeAt(ivec3 whole, vec3 part, vec3 normal, ivec2 size) {
  float toSouth = smoothstep(0.3, 0.7, normal.z * normal.z / max(normal.x * normal.x + normal.z * normal.z, 1e-6));
  return mix(stripeAt(whole.zy, part.zy, size), stripeAt(whole.xy, part.xy, size), toSouth);
}

struct Plot {
  float hash;
  vec2 at;       // metres along its rows and across them
  float border;  // metres to it
};

// Each block of the world has its own direction, its rows are shifted by each other.
Plot plotOf(ivec2 whole, vec2 part, int block, vec2 size) {
  ivec2 big = ivec2(floor(vec2(whole) / float(block)));
  vec2 local = vec2(whole - big * block) + part - 0.5 * float(block);
  float turn = hashOf(big + ivec2(block, 0)) * 3.14159265;
  vec2 way = vec2(cos(turn), sin(turn));
  Plot plot;
  plot.at = vec2(way.x * local.x - way.y * local.y, way.y * local.x + way.x * local.y);
  vec2 q = plot.at / size;
  int line = int(floor(q.y));
  q.x += hashOf(ivec2(line + block, big.x * 31 + big.y));
  vec2 left = min(fract(q), 1.0 - fract(q)) * size;
  vec2 toBlock = 0.5 * float(block) - abs(local);
  plot.border = min(min(left.x, left.y), min(toBlock.x, toBlock.y));
  plot.hash = hashOf(ivec2(int(floor(q.x)) + big.x * 57, line + big.y * 91));
  return plot;
}

struct Stones {
  float hash;   // of the stone
  float joint;  // 1 between stones
  vec2 lean;    // of its rounded edge
};

// size: metres of a stone; shift: of each row by the one before, in stones; joint: metres
Stones stonesAt(vec2 p, vec2 size, float shift, float joint, float pixel) {
  float row = floor(p.y / size.y);
  float along = p.x / size.x + shift * row + 0.3 * shift * hashOf(ivec2(17, int(row)));
  vec2 within = vec2(fract(along), fract(p.y / size.y)) - 0.5;
  vec2 left = (0.5 - abs(within)) * size;
  float nearest = min(left.x, left.y);
  float fine = 1.0 - smoothstep(0.2, 0.7, pixel / min(size.x, size.y));
  float share = 1.0 - (1.0 - 2.0 * joint / size.x) * (1.0 - 2.0 * joint / size.y);
  Stones stones;
  stones.hash = mix(0.5, hashOf(ivec2(int(floor(along)), int(row))), 1.0 - smoothstep(0.4, 1.4, pixel / max(size.x, size.y)));
  stones.joint = mix(share, 1.0 - smoothstep(joint * 0.6, joint * 1.4 + 0.7 * pixel, nearest), fine);
  float slope = (1.0 - smoothstep(joint, joint * 3.5 + pixel, nearest)) * fine;
  stones.lean = left.x < left.y ? vec2(sign(within.x) * slope, 0.0) : vec2(0.0, sign(within.y) * slope);
  return stones;
}

// Plots of gardens, or patches of a court: each cell of a bent grid has one number.
float plotAt(vec2 p, vec2 size, vec3 bend, out float border) {
  vec2 q = (p + 2.6 * (bend.rg - 0.5)) / size;
  q.x += 0.37 * floor(q.y);
  vec2 within = fract(q);
  vec2 left = min(within, 1.0 - within) * size;
  border = min(left.x, left.y);
  return hashOf(ivec2(floor(q)));
}

// What a dry summer makes of a colour, as DrySummer has it.
vec3 dried(vec3 color, int cover, float dryness) { return mix(color, dot(color, vec3(0.3, 0.6, 0.1)) * dryTints[cover].rgb, dryTints[cover].a * dryness); }

Surface surface(SurfacePoint at, MaterialRow row, GroundOwn own) {
  int cover = int(at.uv.x + 0.5);
  float dense = at.uv.y;
  bool isWall = abs(at.normal.y) < 0.5;
  vec2 p = vec2(at.origin.xz % 1024) + at.place.xz;
  if (isWall) p = vec2(dot(p, normalize(vec2(-at.normal.z, at.normal.x) + 1e-6)), float(at.origin.y) + at.place.y);
  float pixel = max(length(dFdx(p)), length(dFdy(p)));

  vec3 wide = sampled(own.noise, p / 256.0).rgb;
  ivec2 whole = at.origin.xz + ivec2(floor(at.place.xz));
  vec2 part = fract(at.place.xz);
  // each alone is a stamp one sees from a hill, 41 m wide: which of the two is seen repeats nowhere
  vec3 middle = mix(sampled(own.noise, aside(p) / 41.0).rgb, sampled(own.noise, aside(aside(p)) / 57.0).rgb, smoothstep(0.35, 0.65, spotAt(whole, part, 53)));
  vec3 fine = sampled(own.noise, p / 7.3).rgb;
  vec3 grain = sampled(own.noise, aside(p) / 1.37).rgb;
  float isNear = 1.0 - smoothstep(0.004, 0.03, pixel);

  Surface s = standardSurface(at, row);
  vec3 color = groundColors[cover];
  float rough = 0.9;
  vec2 lean = vec2(0.0);
  float stains = mix(0.86, 1.14, 0.5 * wide.g + 0.5 * middle.r);

  if (cover == coverAsphalt) {
    // laid in pieces, mended with darker ones
    vec2 patch_ = aside(p) / vec2(17.0, 7.0);
    float isMended = step(0.86, hashOf(ivec2(floor(patch_))));
    vec2 in_ = abs(fract(patch_) - 0.5) * vec2(17.0, 7.0);
    float seam = (1.0 - smoothstep(0.03, 0.03 + pixel + 0.02, min(8.5 - in_.x, 3.5 - in_.y))) * (1.0 - smoothstep(0.02, 0.2, pixel));
    color *= mix(1.0, 0.89, isMended) * (1.0 - 0.3 * seam * isMended);
    color *= stains * mix(0.90, 1.10, middle.g) * mix(0.93, 1.07, fine.g);
    float crack = (1.0 - smoothstep(0.004, 0.012 + 0.5 * pixel, abs(fine.r - 0.52))) * smoothstep(0.55, 0.75, middle.b) * (1.0 - smoothstep(0.01, 0.06, pixel));
    color *= 1.0 - 0.5 * crack;
    color *= mix(1.0, 0.7 + 0.6 * grain.b, isNear);
    lean = (grain.rg - 0.5) * 0.25 * isNear;
    rough = 0.86 - 0.1 * smoothstep(0.55, 0.8, middle.g);
  } else if (cover == coverSetts) {
    Stones stones = stonesAt(p + 0.05 * (fine.rg - 0.5), vec2(0.17, 0.115), 0.5, 0.007, pixel);
    color *= mix(0.72, 1.28, stones.hash) * stains * mix(vec3(0.94, 0.98, 1.05), vec3(1.07, 1.0, 0.92), fine.g);
    color = mix(color, vec3(0.055, 0.050, 0.040), 0.85 * stones.joint);
    lean = 0.45 * stones.lean + (grain.rg - 0.5) * 0.2 * isNear;
    rough = mix(0.62, 0.95, stones.joint);
  } else if (cover == coverSlabs || cover == coverConcrete) {
    Stones stones = stonesAt(p, cover == coverSlabs ? vec2(0.6, 0.4) : vec2(3.0, 3.0), cover == coverSlabs ? 0.5 : 0.0, 0.005, pixel);
    color *= mix(0.88, 1.12, stones.hash) * stains * mix(0.92, 1.08, fine.r);
    color = mix(color, color * 0.45, stones.joint);
    color *= mix(1.0, 0.85 + 0.3 * grain.b, isNear);
    lean = 0.2 * stones.lean + (grain.rg - 0.5) * 0.08 * isNear;
    rough = 0.8;
  } else if (cover == coverMosaic) {
    // panels of dark stones in light ones
    vec2 panel = abs(fract(p / 1.8) - 0.5);
    float isDark = smoothstep(0.30 - pixel, 0.30 + pixel, max(panel.x, panel.y)) * (1.0 - smoothstep(0.40 - pixel, 0.40 + pixel, max(panel.x, panel.y)));
    isDark = mix(isDark, 0.28, smoothstep(0.2, 0.9, pixel));
    Stones stones = stonesAt(p + 0.02 * (fine.rg - 0.5), vec2(0.06, 0.06), 0.5, 0.004, pixel);
    color = mix(color * 1.22, vec3(0.085, 0.085, 0.090), isDark) * mix(0.8, 1.2, stones.hash) * stains;
    color = mix(color, color * 0.4, stones.joint);
    lean = 0.3 * stones.lean;
    rough = 0.72;
  } else if (cover == coverLawn || cover == coverMeadow || cover == coverTurf || cover == coverLitter || cover == coverFlowers) {
    vec3 dry = vec3(0.115, 0.108, 0.045);
    color = mix(color, dry, (cover == coverMeadow ? 0.6 : 0.35) * smoothstep(0.45, 0.85, 0.5 * wide.r + 0.5 * spotAt(whole, part, 149)));
    color = mix(color, color * vec3(0.55, 0.65, 0.6), 0.6 * smoothstep(0.5, 0.85, middle.r));
    if (cover == coverTurf) color *= 1.0 + 0.12 * (1.0 - smoothstep(1.0, 5.0, pixel)) * sign(sin(p.x * 0.65)) ;
    if (cover == coverLitter) color = mix(color, vec3(0.075, 0.050, 0.028), smoothstep(0.35, 0.75, middle.g));
    if (cover == coverFlowers) {
      float hue = hashOf(ivec2(floor(p / 0.9)));
      vec3 bloom = hue < 0.33 ? vec3(0.42, 0.05, 0.06) : hue < 0.66 ? vec3(0.50, 0.33, 0.04) : vec3(0.30, 0.12, 0.34);
      color = mix(vec3(0.04, 0.08, 0.025), bloom, mix(0.35, smoothstep(0.45, 0.6, grain.b), isNear));
    }
    color *= mix(0.88, 1.12, fine.g) * mix(1.0, 0.55 + 0.9 * grain.b, isNear);
    lean = (grain.rg - 0.5) * 0.9 * isNear + (fine.rg - 0.5) * 0.2;
    rough = 0.95;
  } else if (cover == coverField) {
    // each field has its crop and its rows, a border of grass, and tracks of a tractor every 18 m
    Plot field = plotOf(whole, part, 1100, vec2(310.0, 130.0));
    color = cropColors[int(field.hash * 9.0)] * (0.86 + 0.28 * fract(field.hash * 91.7)) * (0.88 + 0.24 * spotsAt(whole, part, 211, 83));
    color *= mix(vec3(1.0), vec3(0.72, 0.70, 0.66), (0.5 + 0.5 * sin(field.at.y * 7.0)) * (1.0 - smoothstep(0.15, 0.6, pixel)));
    float track = abs(abs(fract(field.at.y / 18.0) - 0.5) * 18.0 - 0.9);
    color *= 1.0 - 0.28 * (1.0 - smoothstep(0.2, 0.35 + pixel, track)) * min(1.0, 0.6 / max(pixel, 0.01));
    color *= mix(0.90, 1.10, middle.g) * mix(0.88, 1.12, fine.g) * mix(1.0, 0.55 + 0.9 * grain.b, isNear);
    color = mix(color, vec3(0.055, 0.080, 0.028) * mix(0.8, 1.2, fine.r), (1.0 - smoothstep(0.8, 1.6 + pixel, field.border)) * min(1.0, 2.0 / max(pixel, 0.01)));
    lean = (grain.rg - 0.5) * 0.9 * isNear + (fine.rg - 0.5) * 0.2;
    rough = 0.95;
  } else if (cover == coverWorks) {
    Plot yard = plotOf(whole, part + 1.5 * (fine.rg - 0.5), 700, vec2(52.0, 38.0));
    int kind = yard.hash < 0.48 ? 0 : yard.hash < 0.66 ? 1 : yard.hash < 0.86 ? 2 : 3;
    color = yardColors[kind];
    float detail = 0.30 * (middle.r - 0.5) + 0.22 * (fine.g - 0.5);
    if (kind == 2) {
      Stones plates = stonesAt(yard.at, vec2(6.0, 3.0), 0.0, 0.012, pixel);
      color *= mix(0.88, 1.12, plates.hash) * (1.0 - 0.45 * plates.joint);
    } else if (kind != 3) {
      vec2 patch_ = yard.at / vec2(9.0, 5.0);
      color *= mix(1.0, 0.80, step(0.80, hashOf(ivec2(floor(patch_)))));
    }
    // oil, dust, and weeds where nobody drives
    color *= 1.0 - 0.35 * smoothstep(0.62, 0.80, middle.g) * smoothstep(0.45, 0.7, fine.b);
    color = mix(color, earthColors[1] * 0.9, 0.5 * smoothstep(0.55, 0.80, spotsAt(whole, part, 61, 23) + detail));
    float wild = 0.7 * smoothstep(0.62, 0.80, spotsAt(whole, part, 43, 19) + detail);
    wild = max(wild, 0.6 * (1.0 - smoothstep(0.2, 1.1 + pixel, yard.border)) * smoothstep(0.35, 0.6, fine.r) * min(1.0, 1.0 / max(pixel, 0.01)));
    color = mix(color, earthColors[2], wild);
    color *= (0.88 + 0.24 * spotsAt(whole, part, 211, 83)) * mix(0.90, 1.10, fine.g) * mix(1.0, 0.7 + 0.6 * grain.b, isNear);
    lean = (grain.rg - 0.5) * mix(0.25, 0.8, wild) * isNear;
    rough = 0.9;
  } else if (cover == coverWaste || cover == coverCinders) {
    bool isWaste = cover == coverWaste;
    float detail = 0.34 * (middle.r - 0.5) + 0.26 * (fine.g - 0.5);
    float light = spotsAt(whole, part, 71, 29) + detail;
    color = isWaste ? mix(earthColors[0], earthColors[1], smoothstep(0.2, 0.8, light)) : mix(color, earthColors[1], 0.45 * smoothstep(0.45, 0.75, light));
    // puddles that have dried, and stones
    color *= 1.0 - 0.22 * smoothstep(0.60, 0.75, middle.b);
    float wild = isWaste ? 0.85 * smoothstep(0.48, 0.66, spotsAt(whole, part, 47, 17) + detail) : 0.75 * smoothstep(0.52, 0.70, spotsAt(whole, part, 47, 17) + detail);
    color = mix(color, earthColors[2] * mix(0.75, 1.25, fine.r), wild);
    color *= (0.88 + 0.24 * spotsAt(whole, part, 211, 83)) * mix(0.86, 1.14, fine.g) * mix(1.0, 0.45 + 1.1 * grain.b, isNear);
    lean = (grain.rg - 0.5) * 0.9 * isNear + (fine.rg - 0.5) * 0.25;
    rough = 0.95;
  } else if (cover == coverYard) {
    float isCourt = smoothstep(0.24, 0.40, dense + 0.10 * (middle.g - 0.5));
    float border;
    float plot = plotAt(aside(p), vec2(9.0, 21.0), middle, border);
    float kind = fract(plot * 7.13);
    vec3 garden = mix(vec3(0.048, 0.080, 0.025), vec3(0.075, 0.090, 0.034), kind) * mix(0.85, 1.12, plot);
    garden = mix(garden, vec3(0.095, 0.095, 0.045), 0.5 * smoothstep(0.45, 0.8, middle.r));
    // bushes along the borders of a plot, beds of earth
    garden = mix(garden, vec3(0.036, 0.060, 0.021), 0.5 * smoothstep(0.30, 0.95, fine.r + 0.45 * (1.0 - smoothstep(0.0, 2.0, border)) - 0.15));
    float isPatio = step(0.6, kind) * smoothstep(0.52, 0.80, middle.b + 0.2 * (plot - 0.5));
    garden = mix(garden, vec3(0.125, 0.115, 0.095) * mix(0.85, 1.15, fine.g), isPatio * 0.45);
    float part = plotAt(p, vec2(14.0, 11.0), middle, border);
    vec3 court = part < 0.4 ? vec3(0.155, 0.148, 0.135) : part < 0.7 ? vec3(0.175, 0.155, 0.125) : vec3(0.105, 0.100, 0.093);
    if (part > 0.88) court = vec3(0.055, 0.085, 0.030);
    court *= mix(0.8, 1.2, fine.g);
    color = mix(dried(garden, cover, own.dryness), court, isCourt) * stains;
    color *= mix(1.0, 0.7 + 0.6 * grain.b, isNear);
    lean = (grain.rg - 0.5) * mix(0.7, 0.25, isCourt) * isNear;
    rough = 0.92;
  } else if (cover == coverGravel || cover == coverDirt || cover == coverSand || cover == coverBallast) {
    float coarse = cover == coverBallast ? 0.6 : 0.25;
    color *= stains * mix(0.85, 1.15, fine.g) * mix(1.0, 0.5 + 1.0 * grain.b, isNear * (0.4 + coarse));
    lean = (grain.rg - 0.5) * 1.6 * coarse * isNear;
    if (cover == coverGravel || cover == coverDirt) color = mix(color, vec3(0.06, 0.09, 0.03), 0.5 * smoothstep(0.62, 0.8, middle.b));
    rough = 0.95;
  } else if (cover == coverRock) {
    // where water runs down it is dark, plates have broken off along cracks, and where it is less steep something grows
    ivec3 whole3 = at.origin + ivec3(floor(at.place));
    vec3 part3 = fract(at.place);
    float detail = 0.30 * (middle.r - 0.5) + 0.24 * (fine.g - 0.5);
    float steep = smoothstep(0.10, 0.35, 1.0 - at.normal.y);
    color = mix(rockColors[0], rockColors[1], smoothstep(0.25, 0.75, spotsAt(whole, part, 71, 29) + detail));
    float streak = 0.6 * slopeAt(whole3, part3, at.normal, ivec2(11, 160)) + 0.4 * slopeAt(whole3, part3, at.normal, ivec2(4, 70));
    color = mix(color, rockColors[2], 0.8 * steep * smoothstep(0.48, 0.72, streak + 0.5 * detail));
    float wide_ = 0.03 + 0.07 * pixel;
    color *= 1.0 - 0.6 * (0.03 / wide_) * (1.0 - smoothstep(0.0, wide_, abs(slopeAt(whole3, part3, at.normal, ivec2(67, 19)) + 0.2 * detail - 0.5)));
    color = mix(color, earthColors[2] * mix(0.75, 1.25, fine.r), 0.8 * (1.0 - steep) * smoothstep(0.45, 0.62, spotsAt(whole, part, 47, 17) + detail));
    color *= mix(0.86, 1.14, fine.g) * mix(1.0, 0.5 + 1.0 * grain.b, isNear);
    lean = (middle.rg - 0.5) * 0.3 + (fine.rg - 0.5) * 0.5 + (grain.rg - 0.5) * 0.8 * isNear;
    rough = 0.9;
  } else if (cover == coverSteps) {
    // dense: which way they go, radians
    float along = dot(p, vec2(cos(dense), sin(dense))) / 0.35;
    float tread = fract(along);
    float isFine = 1.0 - smoothstep(0.08, 0.25, pixel);
    color *= stains * mix(1.0, mix(0.35, 1.08, smoothstep(0.0, 0.16, tread)), isFine);
    rough = 0.8;
  } else if (cover == coverAshlar || cover == coverGranite) {
    Stones stones = stonesAt(p, cover == coverAshlar ? vec2(0.95, 0.42) : vec2(1.0, 1.0), 0.5, 0.008, pixel);
    color *= mix(0.78, 1.22, stones.hash) * mix(0.8, 1.2, fine.g) * stains;
    if (cover == coverAshlar) color *= mix(1.0, 0.5, stones.joint);
    color *= mix(1.0, 0.75 + 0.5 * grain.b, isNear);
    lean = (0.35 * stones.lean * (cover == coverAshlar ? 1.0 : 0.0) + (grain.rg - 0.5) * 0.25 * isNear);
    rough = 0.8;
  } else if (cover == coverPlanks) {
    Stones stones = stonesAt(p, vec2(3.0, 0.14), 0.37, 0.004, pixel);
    color *= mix(0.75, 1.25, stones.hash) * mix(0.85, 1.15, fine.g);
    color *= 1.0 - 0.7 * stones.joint;
    rough = 0.8;
  } else if (cover == coverRail) {
    color *= mix(0.85, 1.15, fine.g);
    rough = 0.42;
  } else if (cover == coverPaint) {
    color = vec3(0.80 - 0.42 * smoothstep(0.35, 0.75, fine.g * 0.6 + grain.b * 0.4 * isNear + 0.2 * middle.r));
    rough = 0.7;
  } else {
    color *= stains * mix(0.92, 1.08, fine.g) * mix(1.0, 0.85 + 0.3 * grain.b, isNear);
    rough = 0.85;
  }

  if (cover != coverYard) color = dried(color, cover, own.dryness);
  s.color = color * at.color.rgb;
  if (isWall) {
    vec3 along = normalize(vec3(-at.normal.z, 0.0, at.normal.x) + 1e-6);
    s.normal = normalize(at.normal + lean.x * along + vec3(0.0, lean.y, 0.0));
  } else s.normal = normalize(at.normal + vec3(lean.x, 0.0, lean.y));
  s.roughness = rough;
  return s;
}
