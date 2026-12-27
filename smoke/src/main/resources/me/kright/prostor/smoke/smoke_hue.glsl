// gives: const float smokeScale; const float smokeMost; vec3 smokeThrough(float depth, vec2 unlike); vec3 smokeOfGreen(float through, vec2 unlike)
// takes: smoke_numbers

// `unlike`: by how red and blue of another hue differ from `smokeHue`, so that with none the numbers are these to the last bit

// what smoke lets through, by its depth for green
vec3 smokeThrough(float depth, vec2 unlike) {
  return exp(-depth * smokeHue) * exp(-depth * vec3(unlike.x, 0.0, unlike.y));
}

// by what it lets through of green
vec3 smokeOfGreen(float through, vec2 unlike) {
  return pow(vec3(through), smokeHue) * pow(vec3(max(through, 1e-9)), vec3(unlike.x, 0.0, unlike.y));
}

// what cd/m2 are multiplied by in the tables: a half holds a cloud against the sun and one under the stars
const float smokeScale = 0.25;
// near the end of a half: a cell at a headlamp gets a million lux
const float smokeMost = 6e4;
