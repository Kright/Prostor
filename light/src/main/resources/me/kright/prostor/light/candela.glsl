// gives: vec3 candela(LampRow lamp, vec3 direction, float width); vec3 inLamp(LampRow lamp, vec3 direction)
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

// m2 along the axes of the lamp, by PackedAreas
vec3 lensAreas(LampRow lamp) {
  uint packed = uint(lamp.lens);
  const uint most = (1u << lensAreaBits) - 1u;
  return vec3(packed & most, packed >> lensAreaBits & most, packed >> 2 * lensAreaBits & most) * exp2(float(packed >> 3 * lensAreaBits) - lensExponentsBelow);
}

float mostOf(vec3 areas) { return max(areas.x, max(areas.y, areas.z)); }
