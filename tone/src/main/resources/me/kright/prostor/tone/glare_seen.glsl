// gives: vec3 haloAt(GlareData glare, vec3 ray, int layer); vec4 haloAndCones(GlareData glare, vec3 ray, int layer); vec3 leftOf(GlareData glare, EyeScreen screen, vec3 stored)
// gives: vec3 withGlare(GlareData glare, vec3 stored, vec2 pixel, int layer, out vec4 halo)
// takes: eye_field, picture_light, table

// What the screen cannot show leaves its pixel in part, the halo comes.
vec3 leftOf(GlareData glare, EyeScreen screen, vec3 stored) {
  return stored - glare.moved * overLimit(stored, screen.limit);
}

// in the fourth channel the luminance of it that cones see, by the light of where it comes from
vec4 haloAndCones(GlareData glare, vec3 ray, int layer) {
  vec2 texels = (placeOnMap(ray) - vec2(glare.middleX, glare.middleY)) * vec2(1.0, -1.0) / glare.texel;
  vec2 at = 0.5 + texels / vec2(textureSize(sampler2DArray(arrays[glare.halo], samplers[glare.linear]), 0).xy);
  return glare.strength * textureLod(sampler2DArray(arrays[glare.halo], samplers[glare.linear]), vec3(at, layer), 0.0);
}

vec3 haloAt(GlareData glare, vec3 ray, int layer) { return haloAndCones(glare, ray, layer).rgb; }

// For a tone: what is left of the light of a pixel, and in `halo` what comes there, `haloAndCones`.
vec3 withGlare(GlareData glare, vec3 stored, vec2 pixel, int layer, out vec4 halo) {
  halo = vec4(0.0);
  for (int i = 0; i < glare.count; i++) {
    EyeScreen screen = glare.screens.at[i];
    if (isOn(screen, pixel, layer)) {
      halo = max(haloAndCones(glare, rayOf(screen, pixel), layer), 0.0);
      return max(leftOf(glare, screen, stored), 0.0);
    }
  }
  return stored;
}
