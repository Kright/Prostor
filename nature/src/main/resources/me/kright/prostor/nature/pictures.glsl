// gives: const vec4 noPicture; vec4 pictureOf(int map, vec2 p, mat2 slopes, float metres); vec3 levelLean(vec2 xy); float wetness(float over, float rough)
// takes: sampling
// What the ground and the water at its shore read of a [[GroundPictures]] alike.

const vec4 noPicture = vec4(0.5, 0.5, 0.4, 0.5);

// slopes: of p over the pixel. In a branch, so they are given. A pixel with a sixth of the picture across it sees one colour, and so does one with almost two along it: what is left
// there are the rows in which the picture repeats, a fan of streaks
vec4 pictureOf(int map, vec2 p, mat2 slopes, float metres) {
  vec2 sides = vec2(dot(slopes[0], slopes[0]), dot(slopes[1], slopes[1]));
  float pixel = max(36.0 * min(sides.x, sides.y), 0.35 * max(sides.x, sides.y));
  if (pixel > metres * metres) return noPicture;
  vec4 picture = textureGrad(sampler2D(textures[nonuniformEXT(imageOf(map))], samplers[nonuniformEXT(samplerOf(map))]), p / metres, slopes[0] / metres, slopes[1] / metres);
  return mix(picture, noPicture, smoothstep(0.4, 1.0, pixel / (metres * metres)));
}

// how a level surface leans by the red and the green of a picture
vec3 levelLean(vec2 xy) { return vec3(xy.x - 0.5, 0.0, xy.y - 0.5); }

// over: metres over the water; rough: noise of 97 m, -0.5 to 0.5
float wetness(float over, float rough) { return 1.0 - smoothstep(0.02, 0.40, over + 0.2 * rough); }
