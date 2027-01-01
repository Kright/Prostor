// The road over a bridge and the concrete under it. uv of the road: metres to the left of its middle and along it; of concrete: around its outline and along it.

const int deckAsphalt = 0;
const int deckLined = 1;
const int deckBoards = 2;
const int deckConcrete = 3;

// from the side that it faces most: a skin of small grains, stains of the size of a man, and what rain has drawn down its sides
vec3 concreteColor(DeckOwn own, vec3 p, vec3 n, GroundNoise noise, out vec4 grain) {
  vec3 facing = abs(n);
  vec2 q = facing.y > max(facing.x, facing.z) ? p.xz : (facing.x > facing.z ? p.zy : p.xy);
  mat2 slopes = mat2(dFdx(q), dFdy(q));
  grain = pictureOf(own.soilMap, q, slopes, 1.9);
  vec4 stains = pictureOf(own.rockMap, q * vec2(1.0, 0.3), mat2(slopes[0] * vec2(1.0, 0.3), slopes[1] * vec2(1.0, 0.3)), 4.3);
  return own.concrete * (0.80 + 0.2 * grain.a) * mix(0.78, 1.08, stains.a) * mix(0.94, 1.06, noise.fine.g);
}

Surface surface(SurfacePoint at, MaterialRow row, DeckOwn own) {
  Surface s = standardSurface(at, row);
  vec2 p = vec2(at.origin.xz) + at.place.xz;
  vec3 whole = vec3(p.x, float(at.origin.y) + at.place.y, p.y);
  GroundNoise noise = groundNoise(own.noise, p);
  vec3 n = normalize(at.normal);
  float across = abs(at.uv.x);
  float width = max(length(vec2(dFdx(at.uv.x), dFdy(at.uv.x))), 0.004);
  float pixel = max(length(dFdx(at.uv)), length(dFdy(at.uv)));
  float isFine = 1.0 - smoothstep(1.5, 4.0, pixel);
  s.roughness = 0.9;
  if (own.kind == deckConcrete) {
    vec4 grain;
    s.color = concreteColor(own, whole, n, noise, grain);
    s.occlusion = n.y < -0.5 ? 0.55 : 1.0;
    return s;
  }

  vec4 grain;
  vec3 border = concreteColor(own, whole, n, noise, grain);
  float isRoad = stripShare(across, own.halfWidth, width);
  if (own.kind == deckBoards) {
    // boards across, 0.2 m wide, each of its own tone, dark between them
    float board = at.uv.y / 0.2;
    float wide = max(fwidth(board), 1e-4);
    float gap = stripShare(abs(fract(board) - 0.5) - 0.5, 0.03, wide);
    float tone = fract(sin(floor(board) * 12.9898) * 43758.5453);
    vec4 fibre = pictureOf(own.rockMap, vec2(at.uv.x * 0.25, at.uv.y * 2.0), mat2(dFdx(at.uv) * vec2(0.25, 2.0), dFdy(at.uv) * vec2(0.25, 2.0)), 1.7);
    vec3 wood = own.wood * mix(1.0, 0.75 + 0.5 * tone, isFine) * (0.6 + 0.8 * fibre.a);
    s.color = mix(border, wood * (1.0 - 0.85 * gap), isRoad);
    return s;
  }
  vec4 soil = pictureOf(own.soilMap, turnedAside(p), mat2(turnedAside(dFdx(at.place.xz)), turnedAside(dFdy(at.place.xz))), 2.6);
  soil.xy = 0.5 + turnedBack(soil.xy - 0.5);
  s.color = mix(border, asphaltColor(own.asphalt, soil, noise, across, own.halfWidth, own.kind == deckLined ? width : 0.0, isFine), isRoad);
  s.roughness = mix(s.roughness, asphaltRoughness, isRoad);
  s.normal = normalize(n + isRoad * asphaltRelief * 0.15 * levelLean(soil.xy));
  s.evenNormal = n;
  return s;
}
