// gives: vec3 candela(LampRow lamp, vec3 direction, float width); vec3 inLamp(LampRow lamp, vec3 direction)
// gives: const int beamParts; float beamPartSize(LampRow lamp); vec4 beamPart(LampRow lamp, int i, out float width)
// gives: vec3 lensAreas(LampRow lamp); float mostOf(vec3 areas)
// takes: light_numbers, places, table
// in the axes of the lamp
vec3 inLamp(LampRow lamp, vec3 direction) {
  vec4 rotor = vec4(unpackSnorm2x16(uint(lamp.turn.x)), unpackSnorm2x16(uint(lamp.turn.y)));
  return turned(vec4(rotor.x, -rotor.yzw), direction);
}

// cd towards a unit vector from the lamp; width: radians that who asks takes up as seen from the lamp, 0 for an eye
vec3 candela(LampRow lamp, vec3 direction, float width) {
  vec3 to = inLamp(lamp, direction);
  if (lamp.picture < 0) {
    float share = clamp(to.z * lamp.beamX + lamp.beamY, 0.0, 1.0);
    return lamp.light * (share * share * (3.0 - 2.0 * share));
  }

  // LampRow.picture holds both
  int map = lamp.picture & (1 << beamTextureBits) - 1;
  int smoothly = lamp.picture >> beamTextureBits;
  vec2 size = vec2(textureSize(sampler2D(textures[nonuniformEXT(map)], samplers[nonuniformEXT(smoothly)]), 0));
  vec2 at;
  float mip = 0.0;
  if (lamp.beamX == 0.0) {
    // an octahedron, unfolded: +z in the middle, the middles of the outer texels on its edge
    vec2 square = to.xy / (abs(to.x) + abs(to.y) + abs(to.z));
    if (to.z < 0.0) square = (1.0 - abs(square.yx)) * vec2(square.x < 0.0 ? -1.0 : 1.0, square.y < 0.0 ? -1.0 : 1.0);
    at = 0.5 - 0.5 * square * (size - 1.0) / size;
  } else {
    // a window ahead, dark past its edge
    if (to.z <= 0.0) return vec3(0.0);
    // 1 / its width and the share on the left, 1 / its height and the share below
    vec2 across = unpackHalf2x16(floatBitsToUint(lamp.beamX)).yx;
    vec2 along = unpackHalf2x16(floatBitsToUint(lamp.beamY)).yx;
    vec2 scale = vec2(across.x, along.x);
    at = vec2(across.y, 1.0 - along.y) - scale * to.xy / to.z;
    vec2 texels = scale * size;
    mip = log2(max(width / (to.z * to.z) * max(texels.x, texels.y), 1.0));
  }
  return lamp.light * textureLod(sampler2D(textures[nonuniformEXT(map)], samplers[nonuniformEXT(smoothly)]), at, mip).rgb;
}

// A beam cut into so many parts, for who wants all of its light and not that of one direction
const int beamParts = 16;

// Steradians of a part, about: a window has smaller ones to its sides. 0 for a picture all around, which has no parts: it may be bright where none of them looks
float beamPartSize(LampRow lamp) {
  if (lamp.picture < 0) return 6.2831853 / float(beamParts) * (1.0 + (lamp.beamX > 0.0 ? min(lamp.beamY / lamp.beamX, 1.0) : 1.0));
  if (lamp.beamX == 0.0) return 0.0;
  return 1.0 / (float(beamParts) * unpackHalf2x16(floatBitsToUint(lamp.beamX)).y * unpackHalf2x16(floatBitsToUint(lamp.beamY)).y);
}

// a unit vector to the middle of a part, and its steradians; `candela` there by `width` is the mean of the part
vec4 beamPart(LampRow lamp, int i, out float width) {
  float size = beamPartSize(lamp);
  width = 0.0;
  vec3 to;
  if (lamp.picture < 0) {
    // rings of the same size, from the axis to the side of the cone
    to.z = 1.0 - size * (float(i) + 0.5) / 6.2831853;
    float turn = 2.3999632 * float(i);
    to.xy = sqrt(max(1.0 - to.z * to.z, 0.0)) * vec2(cos(turn), sin(turn));
  } else {
    // 4 x 4 of the window
    vec2 across = unpackHalf2x16(floatBitsToUint(lamp.beamX)).yx;
    vec2 along = unpackHalf2x16(floatBitsToUint(lamp.beamY)).yx;
    vec2 at = (vec2(i & 3, i >> 2) + 0.5) / 4.0;
    to = normalize(vec3((vec2(across.y, 1.0 - along.y) - at) / vec2(across.x, along.x), 1.0));
    size *= to.z * to.z * to.z;
    width = to.z * to.z / (4.0 * max(across.x, along.x));
  }
  vec4 rotor = vec4(unpackSnorm2x16(uint(lamp.turn.x)), unpackSnorm2x16(uint(lamp.turn.y)));
  return vec4(turned(rotor, to), size);
}

// m2 along the axes of the lamp, by PackedAreas
vec3 lensAreas(LampRow lamp) {
  uint packed = uint(lamp.lens);
  const uint most = (1u << lensAreaBits) - 1u;
  return vec3(packed & most, packed >> lensAreaBits & most, packed >> 2 * lensAreaBits & most) * exp2(float(packed >> 3 * lensAreaBits) - lensExponentsBelow);
}

float mostOf(vec3 areas) { return max(areas.x, max(areas.y, areas.z)); }
