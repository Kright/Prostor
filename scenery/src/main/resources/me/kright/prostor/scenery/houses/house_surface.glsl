// All of a house: windows with rooms behind them, joints, tiles, by the HouseCode of its faces. HouseMaterial writes the constants before it: style, wall, roof and foot with the names of their enums.

float chance(vec3 of) {
  vec3 p = fract(of * vec3(0.1031, 0.1030, 0.0973) + 0.137);
  p += dot(p, p.yzx + 33.33);
  return fract((p.x + p.y) * p.z);
}

// soft spots of 1, -1 to 1
float spots(vec2 p, float number) {
  vec2 cell = floor(p);
  vec2 f = p - cell;
  f = f * f * (3.0 - 2.0 * f);
  float low = mix(chance(vec3(cell, number)), chance(vec3(cell + vec2(1.0, 0.0), number)), f.x);
  float high = mix(chance(vec3(cell + vec2(0.0, 1.0), number)), chance(vec3(cell + vec2(1.0, 1.0), number)), f.x);
  return 2.0 * mix(low, high, f.y) - 1.0;
}

// the share of a pixel `wide` around x that lies between two parts of each whole number
float between(float x, float from, float to, float wide) {
  float a = x - 0.5 * wide;
  float b = x + 0.5 * wide;
  float ofA = floor(a) * (to - from) + clamp(fract(a) - from, 0.0, to - from);
  float ofB = floor(b) * (to - from) + clamp(fract(b) - from, 0.0, to - from);
  return clamp((ofB - ofA) / wide, 0.0, 1.0);
}

// the same of one piece
float within(float x, float from, float to, float wide) {
  return clamp((min(x + 0.5 * wide, to) - max(x - 0.5 * wide, from)) / wide, 0.0, 1.0);
}

// a line every so many metres, `half_` metres to each of its sides
float joints(float x, float every, float half_, float wide) { return between(x / every + 0.5, 0.5 - half_ / every, 0.5 + half_ / every, wide / every); }

// of the grain of walls; p, pixel: metres
vec3 grained(vec3 color, int stuff, vec2 p, vec2 pixel, HouseCode code, inout float roughness, inout vec2 lean) {
  float size = max(pixel.x, pixel.y);
  float near = clamp(1.5 - size / 0.03, 0.0, 1.0);
  float wide = spots(p * vec2(0.35, 0.22), code.chance * 255.0);
  if (stuff == wallBrick) {
    float row = floor(p.y / 0.075);
    float upright = joints(p.x + 0.12 * mod(row, 2.0), 0.24, 0.006, pixel.x);
    float level = joints(p.y, 0.075, 0.006, pixel.y);
    float seam = max(upright, level);
    float tone = near > 0.0 ? chance(vec3(floor((p.x + 0.12 * mod(row, 2.0)) / 0.24), row, 3.0)) : 0.5;
    color = mix(color * (0.8 + 0.4 * mix(0.5, tone, near)), vec3(0.36, 0.34, 0.30), 0.75 * seam);
    roughness = 0.9;
  }
  else if (stuff == wallAshlar) {
    float row = floor(p.y / 0.5);
    float seam = max(joints(p.y, 0.5, 0.008, pixel.y), joints(p.x + 0.55 * mod(row, 2.0), 1.1, 0.008, pixel.x));
    float tone = chance(vec3(floor((p.x + 0.55 * mod(row, 2.0)) / 1.1), row, 5.0));
    color *= mix(1.0, 0.92 + 0.16 * tone, clamp(1.5 - size / 0.3, 0.0, 1.0)) * (1.0 - 0.45 * seam);
  }
  else if (stuff == wallRubble) {
    // rows of stones of unlike length
    float faded = clamp(1.6 - size / 0.16, 0.0, 1.0);
    float y = p.y / 0.26 + 0.35 * spots(p * vec2(0.8, 1.3), 6.0) * near;
    float row = floor(y);
    float x = p.x / 0.42 + 7.0 * chance(vec3(row, 3.0, 9.0)) + 0.4 * spots(vec2(p.x * 1.3, row), 5.0);
    float tone = chance(vec3(floor(x), row, 7.0));
    float seam = max(between(x, 0.0, 0.07, pixel.x / 0.42), between(y, 0.0, 0.11, pixel.y / 0.26));
    color *= mix(1.0, 0.68 + 0.62 * tone, faded) * (1.0 - 0.45 * seam) * (1.0 + 0.16 * spots(p * vec2(0.5, 0.7), 8.0));
    color = mix(color, color.ggg * vec3(1.05, 1.0, 0.9), 0.5 * faded * step(0.7, fract(tone * 7.0)));
    lean += 0.16 * faded * vec2(fract(tone * 13.0) - 0.5, fract(tone * 31.0) - 0.5);
  }
  else if (stuff == wallSheets) {
    float faded = clamp(1.5 - pixel.x / 0.12, 0.0, 1.0);
    lean.x += 0.35 * faded * sin(p.x * 6.2832 / 0.25);
    color *= 1.0 - 0.10 * between(p.x / 0.25, 0.0, 0.2, pixel.x / 0.25);
    roughness = 0.5;
  }
  else if (stuff == wallBoards) {
    // each hangs over the one below it
    float faded = clamp(1.5 - size / 0.1, 0.0, 1.0);
    color *= (1.0 - 0.35 * joints(p.y, 0.16, 0.012, pixel.y)) * mix(1.0, 0.94 + 0.10 * chance(vec3(floor(p.y / 0.16), code.chance * 255.0, 8.0)), faded);
    lean.y -= 0.10 * faded;
    roughness = 0.7;
  }
  else if (stuff == wallConcrete) {
    color *= 1.0 - 0.25 * joints(p.y, code.storey, 0.012, pixel.y);
    roughness = 0.8;
  }
  // rain and dust
  float streaks = spots(vec2(p.x * 1.9, p.y * 0.13), code.chance * 255.0 + 31.0);
  color *= 1.0 + 0.05 * wide + 0.06 * streaks * clamp(1.5 - size / 0.6, 0.0, 1.0);
  return color;
}

// What a pane mirrors of the street: the houses across it, which no map of the sky has. How far and how high they are nobody tells it, so they are like the house itself.
// on: metres along their fronts and up them; a: the share that is no sky
vec4 acrossStreet(vec2 on, vec2 pixel, float top, float number) {
  float house = floor(on.x / 15.0);
  float known = clamp(1.5 - pixel.x / 15.0, 0.0, 1.0);
  float tone = mix(0.5, chance(vec3(house, number, 61.0)), known);
  float high = clamp(top, 5.0, 24.0) * (0.8 + 0.4 * tone);
  vec3 front = mix(vec3(0.34, 0.25, 0.14), vec3(0.30, 0.30, 0.29), tone) * (0.55 + 0.3 * fract(tone * 7.0));
  float windows = between(on.x / 2.8, 0.29, 0.71, pixel.x / 2.8) * between(on.y / 3.3, 0.27, 0.80, pixel.y / 3.3);
  front *= 1.0 - 0.7 * windows;
  return vec4(mix(front, vec3(0.09), within(on.y, -1000.0, 0.0, pixel.y)), 1.0 - clamp((on.y - high) / pixel.y + 0.5, 0.0, 1.0));
}

vec3 goodsOf(float tone) {
  return mix(mix(vec3(0.45, 0.12, 0.08), vec3(0.50, 0.40, 0.16), step(0.3, tone)), mix(vec3(0.12, 0.25, 0.32), vec3(0.42, 0.42, 0.38), step(0.8, tone)), step(0.55, tone));
}

// What is behind a pane. p: metres in the window, from its lower left corner; way: into the wall
vec3 roomBehind(vec2 p, vec2 size, vec3 way, float room, bool isShop) {
  vec3 low = vec3(-1.0, -0.8, 0.0);
  vec3 high = vec3(size.x + 1.0, size.y + 0.5, 3.0 + 2.0 * fract(room * 7.0));
  vec3 from = vec3(p, 0.0);
  vec3 along = mix(vec3(-1.0), vec3(1.0), greaterThanEqual(way, vec3(0.0))) * max(abs(way), vec3(1e-4));
  vec3 span = (mix(low, high, step(0.0, way)) - from) / along;
  float far = min(span.x, min(span.y, span.z));
  vec3 met = from + far * way;
  vec3 paper = mix(vec3(0.62, 0.54, 0.40), vec3(0.50, 0.56, 0.54), fract(room * 13.0));
  if (isShop) {
    // what is shown stands close behind the pane
    vec2 shown = p + way.xy / way.z * 0.6;
    float stand = floor(shown.x / 0.62);
    float thing = chance(vec3(stand, room * 255.0, 12.0));
    vec2 off = vec2(abs(fract(shown.x / 0.62) - 0.5) * 0.62, shown.y);
    float tall = 0.35 + 1.3 * fract(thing * 5.0);
    // a figure has a head and shoulders, a box has not
    float half_ = tall > 1.2 ? (off.y > tall - 0.24 ? 0.09 : off.y > tall - 0.75 ? 0.21 : 0.13) : 0.24;
    if (thing > 0.3 && 0.6 < far && off.x < half_ && off.y < tall) return goodsOf(fract(thing * 17.0)) * (0.35 + 0.5 * clamp(off.y / size.y, 0.0, 1.0));
  }
  vec3 color = far == span.y ? (way.y > 0.0 ? vec3(isShop ? 0.3 : 0.75) : vec3(0.25, 0.16, 0.10)) : far == span.x ? 0.8 * paper : paper;
  if (isShop && far == span.z) {
    // shelves with goods
    vec2 cell = floor(met.xy / vec2(0.28, 0.42));
    vec2 in_ = fract(met.xy / vec2(0.28, 0.42));
    float tone = chance(vec3(cell, room * 255.0));
    color = in_.y < 0.1 ? vec3(0.35, 0.27, 0.18) : in_.y < 0.35 + 0.55 * fract(tone * 9.0) && in_.x > 0.12 ? goodsOf(tone) : 0.35 * paper;
  }
  else if (far == span.z && met.y < 0.5 + fract(room * 29.0)) color = mix(vec3(0.12, 0.08, 0.05), vec3(0.3, 0.3, 0.32), fract(room * 31.0));
  vec3 toLamp = vec3(0.5 * size.x, high.y - 0.4, 0.5 * high.z) - met;
  return color * (0.3 + 1.6 / (0.6 + dot(toLamp, toLamp)));
}

Surface wallOf(Surface s, SurfacePoint at, HouseCode code, HouseLight own) {
  int style = code.surface;
  int stuff = styleStuff[style];
  vec2 pixel = max(abs(dFdx(at.uv)) + abs(dFdy(at.uv)), vec2(1e-4));     // bays, metres
  vec2 inMetres = vec2(pixel.x * code.bay, pixel.y);
  float size = max(inMetres.x, inMetres.y);
  vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), at.normal));
  vec3 way = vec3(-dot(at.toEye, right), -at.toEye.y, max(dot(at.toEye, at.normal), 1e-3));
  vec2 lean = vec2(0.0);
  s.roughness = 0.92;
  // where the mirrored look meets the houses across the street; the lower ones have gardens before them
  vec2 opposite = vec2(at.uv.x * code.bay, at.uv.y) + way.xy / way.z * (code.floors < 4 ? 22.0 : 14.0);
  vec2 oppositePixel = max(abs(dFdx(opposite)) + abs(dFdy(opposite)), vec2(1e-3));

  // which storey: the ground floor is higher, more so with a shop
  bool isShop = code.foot == footShops;
  bool isTall = style == styleChurch;
  float ground = code.storey * footHeight[code.foot];
  float top = isTall ? code.storey : ground + float(code.floors - 1) * code.storey;
  if (isTall) top = float(code.floors) * code.storey;
  bool isGround = at.uv.y < ground && !isTall;
  float floorHeight = isTall ? top : isGround ? ground : code.storey;
  float number = isGround || isTall ? 0.0 : floor((at.uv.y - ground) / code.storey) + 1.0;
  float below = isGround || isTall ? 0.0 : ground + (number - 1.0) * code.storey;
  float y = at.uv.y - below;
  float bayNumber = floor(at.uv.x);
  float x = at.uv.x - bayNumber;
  bool isWall = at.uv.y < 0.0 || at.uv.y > top || code.floors == 0;
  bool isGable = at.uv.x > gableFrom / 2.0;
  if (isGable) {
    isGround = false;
    isShop = false;
    floorHeight = 2.9;
    number = floor(at.uv.y / floorHeight) + 40.0;
    y = at.uv.y - (number - 40.0) * floorHeight;
  }

  // the opening
  float share = styleWide[style];
  float sill = styleSill[style];
  float head = floorHeight - styleHead[style];
  int bars = styleBars[style];
  float infill = styleInfill[style];
  if (styleTrim[style] > 0.0 && !isTall) {
    // no two houses have the same windows
    share *= 0.86 + 0.30 * fract(code.chance * 7.3);
    sill += 0.35 * (fract(code.chance * 11.9) - 0.5);
    if (bars == 1 && fract(code.chance * 5.7) > 0.6) bars = 2;
  }
  bool isDoor = false;
  if (isGround && isShop) {
    share = 0.84;
    sill = 0.45;
    head = floorHeight - 0.95;
    bars = 0;
    infill = 1.0;
    isDoor = mod(bayNumber, 3.0) == 1.0;
    if (isDoor) sill = 0.05;
  }
  else if (isGround && code.foot == footDoors && mod(bayNumber, 5.0) == 1.0) {
    isDoor = true;
    share = 1.25 / code.bay;
    sill = -1.0;
    head = min(2.5, floorHeight - 0.3);
  }
  if (style == styleHall && isGround && code.foot == footDoors && mod(bayNumber, 4.0) == 1.0) {
    isDoor = true;
    share = 0.76;
    sill = -1.0;
    head = min(4.2, floorHeight - 0.4);
  }
  if (style == styleHall) sill = max(sill, floorHeight * 0.62);
  if (style == styleGarages) {
    isDoor = isGround;
    sill = -1.0;
    head = isGround ? min(2.3, floorHeight - 0.3) : -0.5;
  }
  if (isDoor) sill = min(sill, 0.0);
  float half_ = 0.5 * share;
  float across = between(at.uv.x, 0.5 - half_, 0.5 + half_, pixel.x);
  float upright = isGround || isTall ? within(y, sill, head, inMetres.y) : between((at.uv.y - ground) / code.storey, sill / code.storey, head / code.storey, inMetres.y / code.storey);
  // a pointed arch
  if (isTall) {
    float over = max(y - (head - 1.2 * share * code.bay), 0.0) / (1.2 * share * code.bay);
    float narrower = half_ * sqrt(max(1.0 - over * over, 0.0));
    across = between(at.uv.x, 0.5 - narrower, 0.5 + narrower + 1e-4, pixel.x);
  }
  if (isGable) {
    // those that the slopes leave whole
    float high_ = (code.storey - leastStorey) * gableRise;
    float halfWidth = 0.25 * float(code.floors) * 3.2;
    float reach = (abs(bayNumber - gableFrom) + half_) * code.bay + 0.35;
    upright = within(y, sill, head, inMetres.y) * step(reach, halfWidth * (1.0 - ((number - 40.0) * floorHeight + head) / high_));
    isWall = true;
  }
  else if (isWall) upright = 0.0;
  // at the top the pixel may reach over the last floor
  float open = across * upright;

  // the wall
  vec2 p = vec2(at.uv.x * code.bay, at.uv.y);
  vec4 mirrored = acrossStreet(opposite, oppositePixel, top, code.chance * 255.0);
  vec3 plain = code.color;
  vec3 light = mix(code.color, vec3(0.62, 0.58, 0.50), 0.55);
  if (stuff == wallGlass) {
    // dark glass before the floors
    s.color = 0.5 * plain + vec3(0.04, 0.05, 0.06);
    s.roughness = 0.12;
    s.metallic = 0.85;
    // who looks down at a tower sees the city in it, which no map of the sky has: it shows the sky as far up as the eye looks down
    lean.y = 0.03 + 0.75 * max(at.toEye.y, 0.0);
    mirrored.a *= 1.0 - smoothstep(-0.05, 0.05, at.toEye.y);
    s.color *= mix(vec3(1.0), mirrored.rgb, mirrored.a);
    s.metallic *= 1.0 - mirrored.a;
  } else s.color = grained(plain, stuff, p, inMetres, code, s.roughness, lean);
  float firm = chance(vec3(floor(bayNumber / 3.0), code.chance * 255.0, 41.0));
  if (isGround && isShop && !isWall) {
    // a board with a name, one for three windows
    vec3 paint = mix(mix(vec3(0.05, 0.10, 0.08), vec3(0.22, 0.03, 0.03), step(0.3, firm)), mix(vec3(0.04, 0.05, 0.09), vec3(0.33, 0.28, 0.18), step(0.8, firm)), step(0.55, firm));
    float board = within(y, floorHeight - 0.82, floorHeight - 0.3, inMetres.y) * between(at.uv.x / 3.0, 0.03, 0.97, pixel.x / 3.0);
    s.color = mix(s.color, paint, board);
    float letters = within(y, floorHeight - 0.68, floorHeight - 0.44, inMetres.y) * between(at.uv.x / 3.0, 0.3, 0.7, pixel.x / 3.0);
    float ink = size < 0.12 ? step(0.38, chance(vec3(floor(at.uv.x * code.bay / 0.13), firm, 2.0))) * between(at.uv.x * code.bay / 0.26, 0.0, 0.72, pixel.x * code.bay / 0.26) : 0.45;
    s.color = mix(s.color, vec3(0.5, 0.47, 0.38), letters * ink);
  }
  if (stuff == wallPanels) {
    float seams = max(joints(at.uv.x * code.bay, code.bay, 0.02, inMetres.x), at.uv.y < ground - 0.1 ? 0.0 : joints(at.uv.y - ground, code.storey, 0.02, inMetres.y));
    s.color *= 1.0 - 0.45 * seams;
    float tone = size < 1.5 ? chance(vec3(bayNumber, number, 77.0 + code.chance * 255.0)) : 0.5;
    s.color *= 0.97 + 0.06 * tone;
  }
  if (stuff == wallTimber && !isGround && at.uv.y >= 0.0) {
    float beams = max(joints(at.uv.x * code.bay, 0.5 * code.bay, 0.08, inMetres.x), max(joints(at.uv.y - ground, code.storey, 0.12, inMetres.y), joints(at.uv.y - ground - sill + 0.12, code.storey, 0.07, inMetres.y)));
    float slant = abs(fract(at.uv.x + 0.5) - 0.5) * code.bay * 1.6;
    if (mod(bayNumber, 3.0) == mod(floor(code.chance * 255.0), 3.0)) beams = max(beams, within(y - slant, 0.0, 0.16, inMetres.y + inMetres.x) * step(y, sill - 0.1));
    s.color = mix(s.color, vec3(0.055, 0.032, 0.02), beams);
  }
  if (infill < 1.0 && !isWall && !isGround) s.color *= mix(1.0, infill, across);

  // ledges, the cornice, the plinth
  float band = styleBand[style];
  if (band > 0.0 && !isWall) {
    float ledge = within(at.uv.y, ground - band, ground, inMetres.y);
    if (!isGround) ledge = max(ledge, 0.7 * between((at.uv.y - ground) / code.storey, 0.0, 0.5 * band / code.storey, inMetres.y / code.storey));
    s.color = mix(s.color, light, ledge);
    s.color *= 1.0 - 0.35 * within(at.uv.y, ground - band - 0.10, ground - band, inMetres.y);
  }
  float cornice = styleCornice[style];
  if (cornice > 0.0 && code.floors > 0 && !isGable) {
    float over = at.uv.y - top;
    s.color = mix(s.color, light, 0.8 * step(0.0, over));
    s.color *= 1.0 - 0.35 * within(over, -0.12, 0.0, inMetres.y) - 0.25 * within(over, 0.18, 0.26, inMetres.y);
  }
  if (code.foot != footUpper && stuff != wallGlass) {
    s.color = mix(s.color, 0.55 * s.color + 0.03, within(at.uv.y, -100.0, style == styleOldPlaster || style == stylePalace ? 0.7 : 0.35, inMetres.y));
    s.color *= 1.0 - 0.22 * exp(-max(at.uv.y, 0.0) * 0.9);
  }

  // the frame of stone around a window, with a sill that stands out
  float trim = styleTrim[style];
  if (trim > 0.0 && (!isWall || isGable && open > 0.0) && !(isGround && isShop) && !isTall) {
    float wider = trim / code.bay;
    float around = between(at.uv.x, 0.5 - half_ - wider, 0.5 + half_ + wider, pixel.x) * within(y, sill - trim, head + trim, inMetres.y);
    s.color = mix(s.color, light, max(around - open, 0.0));
    s.color *= 1.0 - 0.4 * between(at.uv.x, 0.5 - half_ - wider, 0.5 + half_ + wider, pixel.x) * within(y, sill - trim - 0.08, sill - trim, inMetres.y);
  }
  s.normal = normalize(at.normal + lean.x * right + lean.y * vec3(0.0, 1.0, 0.0));
  if (open <= 0.0) return s;

  // how much of a window is known: beyond some metres a pixel all are alike
  float known = clamp(1.6 - size / (0.7 * code.bay), 0.0, 1.0);
  float room = mix(0.5, chance(vec3(bayNumber, number, code.chance * 255.0)), known);
  float window = mix(0.5, chance(vec3(bayNumber + 17.0, number, code.chance * 255.0 + 5.0)), known);
  vec3 pane = vec3(0.03, 0.034, 0.038);
  vec3 bar = style == styleOffices || stuff == wallGlass ? vec3(0.12) : vec3(0.55, 0.53, 0.48);
  // coated glass is a mirror with a tint, and each pane of its own
  if (stuff == wallGlass) pane = (0.8 * plain + vec3(0.10, 0.125, 0.145)) * (0.82 + 0.36 * room);

  // the window stands behind the wall, so its sides are seen
  float wide = share * code.bay;
  float high = head - sill;
  vec2 q = vec2((x - 0.5 + half_) * code.bay, y - sill);
  float near = clamp(2.0 - size / 0.05, 0.0, 1.0);
  float reveal = 0.0;
  if (near > 0.0 && styleRecess[style] > 0.0) {
    q += way.xy / way.z * styleRecess[style] * near;
    vec2 inside = min(q, vec2(wide, high) - q);
    reveal = 1.0 - clamp(min(inside.x, isDoor && isGround ? inside.x : inside.y) / size + 0.5, 0.0, 1.0);
  }
  // bars
  vec2 border = min(q, vec2(wide, high) - q);
  float thick = isShop && isGround ? 0.05 : 0.055;
  float bars_ = max(1.0 - clamp((border.x - thick) / inMetres.x + 0.5, 0.0, 1.0), 1.0 - clamp((border.y - thick) / inMetres.y + 0.5, 0.0, 1.0));
  if (bars == 1) bars_ = max(bars_, max(within(q.x - 0.5 * wide, -0.035, 0.035, inMetres.x), within(q.y - 0.68 * high, -0.03, 0.03, inMetres.y)));
  else if (bars == 2) bars_ = max(bars_, within(q.x - (0.35 + 0.3 * step(0.5, code.chance)) * wide, -0.035, 0.035, inMetres.x));
  else if (bars == 3) bars_ = max(bars_, max(joints(q.x, wide / max(floor(wide / 0.45), 1.0), 0.015, inMetres.x), joints(q.y, high / max(floor(high / 0.5), 1.0), 0.015, inMetres.y)));
  // of a window smaller than a pixel some fifth is frame
  bars_ = mix(0.2, bars_, clamp(1.8 - size / 0.35, 0.0, 1.0));

  vec3 behind = pane;
  float curtain = 0.0;
  float blind = 0.0;
  bool isHome = style != styleBelfry && style != styleOffices && stuff != wallGlass && style != styleChurch && !(isGround && isShop) && !isDoor;
  if (isHome) {
    float drawn = window < 0.15 ? 1.0 : 0.55 * fract(window * 9.0);
    curtain = mix(0.25, clamp((drawn * 0.5 * wide - border.x) / inMetres.x + 0.5, 0.0, 1.0), known * clamp(1.8 - size / 0.35, 0.0, 1.0));
    behind = mix(pane, vec3(0.42, 0.40, 0.36) * (0.8 + 0.2 * near * sin(q.x * 60.0)), 0.75 * curtain);
  } else if (isGround && isShop) {
    // the shop, by the light of the day
    behind = near > 0.0 ? mix(vec3(0.06), 0.16 * roomBehind(q, vec2(wide, high), way, room, true), near) : vec3(0.06);
  } else if (style == styleOffices || stuff == wallGlass) {
    // blinds, here and there
    float down = window < 0.2 ? fract(window * 17.0) * high : 0.0;
    blind = within(q.y, high - down, high, inMetres.y);
    behind = mix(pane, mix(pane, vec3(0.30, 0.30, 0.29), 0.3), blind);
  }
  float smooth_ = 0.05;
  if (isDoor && isGround && !isShop) {
    vec3 paint = mix(mix(vec3(0.10, 0.055, 0.03), vec3(0.05, 0.09, 0.07), step(0.5, code.chance)), vec3(0.16, 0.17, 0.18), step(0.8, fract(code.chance * 3.7)));
    if (style == styleGarages) paint = mix(mix(vec3(0.16, 0.05, 0.03), vec3(0.06, 0.12, 0.08), step(0.35, window)), mix(vec3(0.10, 0.14, 0.19), vec3(0.24, 0.24, 0.23), step(0.8, window)), step(0.6, window));
    behind = paint;
    smooth_ = 0.5;
    bars_ = style == styleHall ? 0.0 : 0.4 * within(q.x - 0.5 * wide, -0.02, 0.02, inMetres.x);
  }
  vec3 glass = mix(behind, isDoor && isGround && !isShop ? 0.4 * behind : bar, bars_);
  glass = mix(glass, 0.45 * plain, reveal);
  s.color = mix(s.color, glass, open);
  float dull = mix(mix(smooth_, 0.6, bars_), 0.9, reveal);
  s.roughness = mix(s.roughness, dull, open);
  float coat = stuff == wallGlass ? 0.85 : style == styleOffices ? 0.25 : 0.0;
  float pane_ = open * (1.0 - bars_) * (1.0 - reveal) * (isDoor && isGround && !isShop ? 0.0 : mirrored.a);
  s.metallic = mix(s.metallic, coat * (1.0 - bars_) * (1.0 - 0.3 * blind) * (1.0 - mirrored.a), open);
  // what is no sky is a colour of the pane, and the sky is mirrored no more
  s.color = mix(s.color, s.color * mirrored.rgb, pane_ * coat) + pane_ * (1.0 - coat) * (0.04 + 0.96 * pow(1.0 - way.z, 5.0)) * mirrored.rgb;
  s.specular *= 1.0 - pane_;
  // no two panes stand quite even
  vec2 bend = 0.012 * known * (vec2(fract(room * 37.0), fract(room * 53.0)) - 0.5) * open;
  s.normal = normalize(s.normal + bend.x * right + bend.y * vec3(0.0, 1.0, 0.0));

  // at night
  bool isOffice = style == styleOffices || stuff == wallGlass;
  // in a church there is light in all of it or in none
  float share_ = isGround && isShop ? own.shops : isTall ? step(fract(code.chance * 9.7), 0.4) * step(0.01, own.lit) : own.lit * (isOffice ? 0.5 : 1.0);
  if (share_ > 0.0 && !(isDoor && isGround && !isShop)) {
    // rooms far away are taken together, two by two, four by four, so that lights stay points and do not flicker
    float level = max(log2(size / (0.45 * code.bay)), 0.0);
    float coarse = exp2(floor(level));
    float finer = chance(vec3(floor(vec2(bayNumber, number) / coarse), code.chance * 255.0 + 91.0 + coarse));
    float coarser = chance(vec3(floor(vec2(bayNumber, number) / (2.0 * coarse)), code.chance * 255.0 + 91.0 + 2.0 * coarse));
    if (isGround && isShop) finer = coarser = fract(firm * 57.0);
    if (isOffice) finer = mix(finer, chance(vec3(floor(bayNumber / 6.0), number, 3.0)), 0.5);
    own.nits *= isHome || isTall ? 1.0 : 0.4;
    float isLit = mix(step(finer, share_), step(coarser, share_), fract(level));
    vec3 warmth = mix(vec3(1.0, 0.40, 0.10), vec3(1.0, 0.54, 0.20), fract(finer * 19.0));
    float lamp = fract(finer * 41.0);
    if (isHome && lamp < 0.25) warmth = lamp < 0.05 ? vec3(0.82, 0.90, 1.0) : vec3(1.0, 0.84, 0.64);
    if (isTall) warmth = vec3(1.0, 0.50, 0.18);
    else if (isGround && isShop) warmth = mix(vec3(1.0, 0.58, 0.27), vec3(1.0, 0.84, 0.66), fract(firm * 23.0));
    else if (!isHome) warmth = mix(vec3(1.0, 0.68, 0.38), vec3(0.86, 0.94, 1.0), fract(code.chance * 5.3));
    // lamps hang at the ceiling
    vec3 seen = isGround && isShop ? vec3(0.15 + 0.45 * clamp(q.y / high, 0.0, 1.0)) : vec3(0.55);
    if (near > 0.0 && isLit > 0.0) seen = mix(seen, roomBehind(q, vec2(wide, high), way, room, isGround && isShop), near);
    seen = mix(seen, vec3(0.45, 0.40, 0.32), 0.8 * curtain);
    // from the side the wall hides the pane
    s.emission = open * smoothstep(0.02, 0.3, way.z) * (1.0 - bars_) * (1.0 - reveal) * isLit * own.nits * (isGround && isShop ? 0.55 * exp2(-1.6 * fract(firm * 31.0)) : isTall ? 0.025 : 1.5 * exp2(-1.5 * fract(finer * 23.0))) * warmth * seen;
  }
  return s;
}

Surface roofOf(Surface s, SurfacePoint at, HouseCode code) {
  int stuff = code.surface - firstRoof;
  vec2 p = at.uv;
  vec2 pixel = max(abs(dFdx(p)) + abs(dFdy(p)), vec2(1e-4));
  float size = max(pixel.x, pixel.y);
  float number = code.chance * 255.0;
  float wide = spots(p * 0.21, number) + 0.5 * spots(p * 0.9, number + 1.0);
  vec3 up = normalize(vec3(0.0, 1.0, 0.0) - at.normal.y * at.normal + vec3(1e-4, 0.0, 0.0));
  vec3 right = cross(up, at.normal);
  s.color = code.color;
  s.roughness = 0.9;
  if (stuff == roofTiles || stuff == roofSlates) {
    bool isTile = stuff == roofTiles;
    vec2 of = isTile ? vec2(0.22, 0.32) : vec2(0.30, 0.22);
    float near = clamp(1.6 - size / (0.6 * of.x), 0.0, 1.0);
    float row = floor(p.y / of.y);
    float shift = 0.5 * mod(row, 2.0);
    float tone = mix(0.5, chance(vec3(floor(p.x / of.x + shift), row, number)), clamp(1.6 - size / of.x, 0.0, 1.0));
    float seams = max(between(p.y / of.y, 0.0, 0.16, pixel.y / of.y), 0.7 * between(p.x / of.x + shift, 0.0, 0.12, pixel.x / of.x));
    s.color *= (0.78 + 0.44 * tone) * (1.0 - 0.5 * seams) * (1.0 + 0.11 * wide);
    // moss and soot
    s.color = mix(s.color, vec3(0.06, 0.055, 0.045), 0.20 * clamp(wide + 0.2, 0.0, 1.0));
    if (isTile) s.normal = normalize(at.normal + 0.35 * near * sin((p.x / of.x + shift) * 6.2832) * right);
    s.roughness = isTile ? 0.85 : 0.6;
  }
  else if (stuff == roofMetal || stuff == roofCopper || stuff == roofGold) {
    float seam = between(p.x / 0.6, 0.0, 0.07, pixel.x / 0.6);
    s.color *= (1.0 - 0.35 * seam) * (1.0 + 0.10 * wide);
    s.roughness = 0.45;
    if (stuff == roofGold) {
      s.metallic = 1.0;
      s.roughness = 0.28;
      s.color = code.color;
    }
  }
  else if (stuff == roofGravel) {
    // strips of felt, puddles that have dried
    s.color *= 1.0 + 0.16 * (chance(vec3(floor(p / vec2(14.0, 9.0)), number)) - 0.5);
    float strips = between(p.x / 1.1, 0.0, 0.04, pixel.x / 1.1);
    s.color *= (1.0 + 0.16 * wide) * (1.0 - 0.18 * strips);
    s.color *= 1.0 + 0.2 * (spots(p * 9.0, 4.0)) * clamp(1.5 - size / 0.08, 0.0, 1.0);
  }
  else if (stuff == roofConcrete) s.color *= 1.0 + 0.10 * wide;
  else if (stuff == roofLawn) s.color *= 1.0 + 0.3 * wide;
  else if (stuff == roofPanes) {
    float frames = max(joints(p.x, 0.9, 0.03, pixel.x), joints(p.y, 1.6, 0.03, pixel.y));
    s.color = mix(s.color, vec3(0.3), frames);
    s.roughness = mix(0.06, 0.5, frames);
  }
  return s;
}

// The light of lamps that stand before a wall, one every seven metres, and look up it: cones that run into each other higher up. on: metres along the wall and over its foot; tall: metres of all of it
vec3 fromBelow(vec2 on, vec2 pixel, float tall, vec3 wall, vec3 bent, float number) {
  const float apart = 7.0;
  float over = max(on.y, 0.0);
  float seen = clamp(1.5 - pixel.x / (0.4 * apart), 0.0, 1.0);
  float cones = 1.0 + seen * 0.65 * exp(-over / 6.0) * cos(6.2832 * on.x / apart);
  float share = over / (3.0 + 0.32 * tall);
  float light = cones * smoothstep(-1.0, 1.6, on.y) / (1.0 + share * share);
  // each side by lamps of its own, or a tower has no corners
  vec2 side = vec2(cos(6.2832 * number), sin(6.2832 * number));
  light *= 0.68 + 0.42 * dot(wall.xz, side);
  // what stands out is lit on its lower side
  vec3 toLamp = normalize(wall - vec3(0.0, 1.2, 0.0));
  light *= clamp(dot(bent, toLamp) / max(dot(wall, toLamp), 0.1), 0.3, 1.7);
  return max(light, 0.0) * mix(vec3(1.0, 0.47, 0.13), vec3(1.0, 0.60, 0.27), fract(number * 13.0));
}

Surface surface(SurfacePoint at, MaterialRow row, HouseShown own) {
  HouseCode code = houseCode(at, own.frame);
  at.color = vec4(1.0);
  Surface s = standardSurface(at, row);
  s.emission = vec3(0.0);
  s.normal = at.normal;
  s.metallic = 0.0;
  HouseLight light = own.isShining != 0 ? own.light.at[0] : HouseLight(0.0, 0.0, 0.0, 0.0);
  bool isWall = code.surface < firstRoof;
  s = isWall ? wallOf(s, at, code, light) : roofOf(s, at, code);
  if (code.isSight && light.sights > 0.0) {
    vec2 on = isWall ? vec2(at.uv.x * code.bay, at.uv.y) : at.uv + vec2(0.0, 4.0);
    // a roof sees nothing of them unless it is steep, as a spire and the sides of a dome
    float steep = isWall ? 1.0 : 0.7 * pow(clamp(1.0 - at.normal.y, 0.0, 1.0), 2.0);
    s.emission += light.sights * steep * s.color * fromBelow(on, max(abs(dFdx(on)) + abs(dFdy(on)), vec2(1e-3)), isWall ? float(code.floors) * code.storey : 20.0, at.normal, s.normal, code.chance);
  }
  return s;
}
