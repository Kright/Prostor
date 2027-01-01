// A vertex knows the root of its blade, that is its place, and where in the blade it is; here the blade is made of that, on the ground as it is drawn in this frame.
// uv: across the blade from -1 to 1 and 10 for each `part`, along it from 0 to 1. color: root of the rank, tone, how tall, how bent.
// Of a card uv is that of its picture, and in the last of the colour is its side.

const int grassBlade = 0;

vec2 randomOf(ivec2 square) {
  uvec2 h = uvec2(square) * uvec2(1597334673u, 3812015801u);
  uint a = (h.x ^ h.y) * 1597334673u;
  uint b = (a ^ (a >> 15)) * 2654435761u;
  return vec2(a >> 16, b >> 16) / 65536.0;
}

vec2 wayOf(float turn) { return vec2(cos(turn), sin(turn)); }

// 0 to 1, how much of its height grass has at a place
float grownAt(vec4 look, vec4 mark, float paint, float height, GroundNoise noise, float bare, float litter, GrassOwn own, vec2 p) {
  float spots = 0.6 * sampled(own.noise, p / 37.0).g + 0.4 * sampled(own.noise, p.yx / 6.1).g;
  float grown = mix(0.45, 1.0, smoothstep(0.32, 0.62, spots));
  float ragged = 0.9 * (noise.fine.g - 0.5);
  float beside = smoothstep(-0.05, 1.1, look.z + ragged);
  float between = int(round(paint * 255.0)) == roadRuts && look.z < 0.0 ? 0.42 * (1.0 - smoothstep(0.15, 0.45, abs(look.w) + 0.5 * ragged)) : 0.0;
  grown = max(grown * beside, between);
  float overWater = (own.frame.at[0].ground.at[0].water + own.frame.at[0].sandTo - height - 1.4 * (noise.middle.g - 0.5)) / 0.6;
  grown *= (1.0 - smoothstep(-1.0, 0.4, overWater)) * (1.0 - smoothstep(0.0, 0.5, bare)) * (1.0 - 0.85 * litter);
  return grown * (1.0 - smoothstep(own.frame.at[0].snowFrom - 170.0, own.frame.at[0].snowFrom - 60.0, height + 60.0 * (noise.middle.g - 0.5)));
}

// the share of blades at a distance
float staying(float far, float whole) { return pow(max((far + grassSlope) / whole, 1.0), -grassPower); }

// how much a wheel or a foot lies on it, and which way it is bent by that
vec3 pressedAt(GrassFrameAt frame, vec3 root, float tall) {
  vec3 pressed = vec3(0.0);
  for (int i = 0; i < frame.at[0].pressCount; i++) {
    float radius = frame.at[0].presses[4 * i + 3];
    vec3 away = root - vec3(frame.at[0].presses[4 * i], frame.at[0].presses[4 * i + 1], frame.at[0].presses[4 * i + 2]);
    float far = length(away.xz);
    float share = (1.0 - smoothstep(0.75, 1.15, far / radius)) * (1.0 - smoothstep(radius, radius + max(tall, 0.05), -away.y));
    if (share > pressed.z) pressed = vec3(away.xz / max(far, 1e-3), share);
  }
  return pressed;
}

vec3 moved(inout VertexPoint at, GrassOwn own) {
  GrassFrameAt frame = own.frame;
  GroundViewAt ground = frame.at[0].ground;
  WindViewAt wind = frame.at[0].wind;
  bool isCard = own.isCards != 0;
  vec3 eye = vec3(frame.at[0].eyeX, frame.at[0].eyeY, frame.at[0].eyeZ);

  // each square has the blades of the one mesh pushed aside in it by another way, those over its edge come in at the other
  ObjectPlace stand = push.places.at[at.object];
  vec2 middle = vec2(stand.metres.xz) + stand.inside.xz;
  vec2 shift = randomOf(ivec2(floor(middle / grassSide)));
  vec2 inSquare = at.place.xz + vec2(at.origin.xz) - middle;
  vec2 p = middle + mod(inSquare + (0.5 + shift) * grassSide, grassSide) - 0.5 * grassSide;

  // fewer of them far away, each wider
  float whole = (isCard ? cardWide : grassWide) / (grassNarrowest * frame.at[0].pixel);
  float rank = at.color.r * at.color.r;
  // most that are gone are known by the middle of their square, before the ground is read for them
  float farAtLeast = distance(vec3(p.x, float(stand.metres.y) + stand.inside.y, p.y), eye) - grassReach;
  if (staying(farAtLeast, whole) <= rank) return at.place;

  float away = groundDistance(ground, p);
  int level = groundLevel(ground, away);
  float slide = groundSlide(ground, away, level);
  vec4 look = groundWindow(ground.at[0].looks, p, level);
  vec4 mark = groundWindow(ground.at[0].marks, p, level);
  float beforePlot = fromPlot(mark, level);
  if (slide > 0.0) {
    look = mix(look, groundWindow(ground.at[0].looks, p, level + 1), slide);
    mark = mix(mark, groundWindow(ground.at[0].marks, p, level + 1), slide);
  }
  mark.r = shadeAt(ground, p, mark.r);
  float paint = texelFetch(sampler2DArray(arrays[ground.at[0].marks], samplers[push.repeating]), ivec3(ivec2(round(p / groundTexel(level))) & (groundSide - 1), level), 0).a;
  float height = heightAt(ground, p);
  vec3 up = upFrom(look.xy);
  vec3 root = vec3(p.x, height, p.y);
  vec3 toEye = eye - root;
  float far = length(toEye);

  GroundNoise noise = groundNoise(own.noise, p);
  float bare = bareness(up.y, frame.at[0].rockUnder, noise);
  float litter = litterShare(up.y, noise, mark.r, 0.4);
  float heath = heathShare(height, frame.at[0].heathFrom, noise);
  float grown = grownAt(look, mark, paint, height, noise, bare, litter, own, p) * mix(1.0, 0.5, heath) * smoothstep(0.0, 0.2, beforePlot);
  float farness = smoothstep(0.45, 1.0, far / frame.at[0].end);
  grown *= 1.0 - farness;

  float times = max((far + grassSlope) / whole, 1.0);
  float stays = staying(far, whole) * mix(1.0, 0.3, smoothstep(0.35, 0.8, mark.r));
  float ofRank = clamp((stays / max(rank, 1e-4) - 1.0) / (grassFading - 1.0), 0.0, 1.0);
  float tone = at.color.g;
  // the contrast of one blade and the next is for those that are seen one by one
  float plain = max(0.75 * smoothstep(5.0, 40.0, far), farness);
  // a card is many blades: it differs from the next by less
  float alike = isCard ? max(plain, 0.65) : plain;

  int part = isCard ? grassBlade : int(round(0.1 * at.uv.x));
  float across = isCard ? 2.0 * at.color.a - 1.0 : at.uv.x - 10.0 * float(part);
  float along = isCard ? 1.0 - at.uv.y : part == grassHead ? 1.0 : at.uv.y;

  float tall = frame.at[0].tall * grown * ofRank * (isCard ? 0.55 + 0.45 * at.color.b : 0.42 + 0.58 * at.color.b * at.color.b);
  vec3 petals = vec3(0.0);
  if (part != grassBlade) {
    // flowers stand in patches, each kind in its own, with a few of the others among them
    float inPatch = sampled(own.noise, turnedAside(p) / 41.0).r + 0.25 * (sampled(own.noise, p / 5.3).g - 0.5);
    float kind = fract(2.0 * sampled(own.noise, p.yx / 83.0 + 0.37).r + 0.35 * tone);
    petals = kind < 0.36 ? vec3(0.62, 0.60, 0.54) : kind < 0.68 ? vec3(0.60, 0.40, 0.015) : vec3(0.23, 0.13, 0.46);
    bool isThere = at.color.b < frame.at[0].flowers * (0.05 + 0.95 * smoothstep(0.48, 0.72, inPatch));
    tall = isThere && grown > 0.25 ? frame.at[0].tall * grown * ofRank * (0.62 + 0.4 * tone) : 0.0;
  }
  vec3 local = root - vec3(at.origin);
  // nothing of it is seen: all its corners in one place
  if (tall < 0.02) return local - vec3(0.0, 0.3, 0.0);

  vec2 alone = normalize(at.normal.xz);
  vec2 facing = normalize(mix(alone, wayOf(12.0 * sampled(own.noise, p / 11.0).b + 9.0 * noise.fine.r), 0.45) + 1e-4);
  vec2 blown = windAt(wind, p);
  float seconds = wind.at[0].seconds;
  float strong = length(blown);
  // each to and fro at its own pace, the more the wind blows; far away it would be a flicker
  float flutter = 0.10 * sin((3.1 + 2.0 * tone) * seconds + 40.0 * tone + 1.7 * p.x) / (1.0 + 0.05 * far);
  float yields = tall / (tall + 0.25);
  vec2 lean = facing * (isCard ? 0.12 : part == grassBlade ? 0.15 + 1.0 * at.color.a : 0.12) + blown * yields * (0.085 + flutter);
  vec3 pressed = pressedAt(frame, root, tall);
  lean = mix(lean, pressed.xy * 1.3, pressed.z);
  float bent = length(lean);
  lean *= min(1.0, 1.25 / max(bent, 1e-3));
  bent = min(bent, 1.25);
  // as long as it was: what goes aside is missing above
  float drop = 1.0 - sqrt(1.0 - 0.6 * bent * bent) + 0.35 * pressed.z * (0.5 + 0.5 * tone);

  vec2 aside = vec2(-facing.y, facing.x);
  vec2 beside = normalize(vec2(-toEye.z, toEye.x) + 1e-4);
  aside = normalize(mix(aside, dot(aside, beside) < 0.0 ? -beside : beside, isCard ? 0.0 : mix(0.3, 0.8, smoothstep(5.0, 25.0, far))) + 1e-4);

  vec3 place = local;
  place.xz += lean * tall * along * along;
  place.y += tall * (along - drop * along * along);
  vec3 grows = normalize(vec3(2.0 * along * lean.x, 1.0 - 2.0 * drop * along, 2.0 * along * lean.y) + vec3(0.0, 1e-3, 0.0));
  vec3 side = vec3(aside.x, 0.0, aside.y);
  vec3 flat_ = normalize(cross(side, grows));
  float wide = max(isCard ? cardMetres * pow(times, 0.7 * grassPower) : grassWide * times, 0.0);

  vec3 meadow = mix(meadowColor(frame.at[0].green, frame.at[0].dry, noise, mark.r), heathColor(frame.at[0].heath, noise), heath);
  vec3 blade = meadow * mix(vec3(0.80, 0.84, 0.84), vec3(1.18, 1.18, 1.10), mix(tone, 0.5, alike));
  // some are straw
  if (!isCard) blade = mix(blade, 1.1 * frame.at[0].dry, step(0.92, fract(7.0 * tone)) * 0.8 * (1.0 - farness));
  // darker among the others, and by the end of all as the ground
  float shaded = mix(mix(0.78, 1.18, along), 1.0, plain);
  float open = mix(mix(0.65, 1.0, along), 0.92, plain) * mark.g * skyAtFoot(mark.r);

  if (isCard) {
    place += side * across * 0.5 * wide;
    at.color = vec4(2.0 * blade * shaded, open);
    at.normal = normalize(up + 0.35 * (1.0 - farness) * flat_);
    return place;
  }
  if (part == grassHead) {
    float size = max(0.013 + 0.012 * at.color.a, 1.1 * frame.at[0].pixel * far);
    vec3 axis = normalize(vec3(0.9 * facing.x, 0.8, 0.9 * facing.y) + toEye / far * smoothstep(3.0, 12.0, far) * 2.0);
    vec3 right = normalize(cross(axis, vec3(0.3, 0.1, 1.0)));
    place += size * (right * across + cross(axis, right) * at.uv.y);
    at.color = vec4(petals * mix(0.8, 1.1, tone), open);
    at.normal = normalize(up + 0.6 * axis);
    return place;
  }
  if (part == grassStem) wide = max(0.4 * wide, 0.8 * frame.at[0].pixel * far);
  place += side * across * 0.5 * wide * (1.0 - along * along);
  at.color = vec4(blade * shaded, open);
  // the light of a meadow is that of its ground, with some of each blade in it
  at.normal = normalize(up + (1.0 - farness) * (0.75 * flat_ + 0.30 * across * side));
  return place;
}
