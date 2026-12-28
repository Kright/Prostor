// gives: vec3 smokeCellMiddle(SmokeLevel level, ivec3 cell); ivec2 smokeCellTexel(int level, ivec3 cell)
// gives: float smokeLevelShare(SmokeLevel level, vec3 place); vec4 smokeOfLevel(SmokeCells cells, uint table, int level, vec3 place)
// gives: vec4 smokeOfGrid(SmokeCells cells, uint table, vec3 place, vec4 outside)
// gives: vec3 smokeTint(SmokeCells cells, uint table, vec3 place)
// gives: vec2 wayInBox(vec3 low, vec3 high, vec3 from, vec3 way)
// takes: smoke_numbers, table

// Cells of the world, x, up and z; each level three times as coarse as the one before. A level is 8 x 2 tiles of an image, one for each height.

vec3 smokeCellMiddle(SmokeLevel level, ivec3 cell) {
  return level.corner + (vec3(cell) + 0.5) * level.cell;
}

ivec2 smokeCellTexel(int level, ivec3 cell) {
  return ivec2(cell.y & 7, 2 * level + (cell.y >> 3)) * 64 + cell.xz;
}

// 1 inside, 0 where nothing is known: at its edge a level goes over to the next one, and so where it gets finer than what is seen
float smokeLevelShare(SmokeLevel level, vec3 place) {
  vec3 at = (place - level.corner) / level.cell;
  vec3 edge = min(at, smokeLevelSize - at);
  return level.share * clamp(0.5 * min(edge.x, min(edge.y, edge.z)) - 0.5, 0.0, 1.0);
}

vec4 smokeOfLevel(SmokeCells cells, uint table, int level, vec3 place) {
  SmokeLevel own = cells.levels.at[level];
  vec3 at = clamp((place - own.corner) / own.cell, vec3(0.5), smokeLevelSize - 0.5);
  float height = at.y - 0.5;
  int below = min(int(height), 14);
  vec2 size = 64.0 * vec2(8.0, 2.0 * float(cells.count));
  vec2 lower = (vec2(smokeCellTexel(level, ivec3(0, below, 0))) + at.xz) / size;
  vec2 upper = (vec2(smokeCellTexel(level, ivec3(0, below + 1, 0))) + at.xz) / size;
  return mix(textureLod(sampler2D(textures[table], samplers[cells.linear]), lower, 0.0),
             textureLod(sampler2D(textures[table], samplers[cells.linear]), upper, 0.0), height - float(below));
}

vec4 smokeOfGrid(SmokeCells cells, uint table, vec3 place, vec4 outside) {
  vec4 sum = vec4(0.0);
  float left = 1.0;
  for (int level = 0; level < cells.count && left > 0.0; level++) {
    float share = smokeLevelShare(cells.levels.at[level], place);
    if (share > 0.0) {
      sum += left * share * smokeOfLevel(cells, table, level, place);
      left *= 1.0 - share;
    }
  }
  return sum + left * outside;
}

// the colour of the smoke at a place where there is some
vec3 smokeTint(SmokeCells cells, uint table, vec3 place) {
  vec4 found = smokeOfGrid(cells, table, place, vec4(0.0));
  return found.w > 0.0 ? found.xyz / found.w : vec3(smokeAlbedo);
}

// from where to where a way goes through a box, metres; nowhere if the first is not less
vec2 wayInBox(vec3 low, vec3 high, vec3 from, vec3 way) {
  vec3 inverse = 1.0 / mix(way, vec3(1e-6), lessThan(abs(way), vec3(1e-6)));
  vec3 one = (low - from) * inverse;
  vec3 other = (high - from) * inverse;
  vec3 comes = min(one, other);
  vec3 goes = max(one, other);
  return vec2(max(max(comes.x, comes.y), max(comes.z, 0.0)), min(min(goes.x, goes.y), goes.z));
}
