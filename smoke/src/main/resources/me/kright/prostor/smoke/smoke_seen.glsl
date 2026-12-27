// gives: vec4 smokeBefore(SmokeSeen smoke, vec3 direction, float metres); vec3 smokeShare(SmokeSeen smoke, vec3 from, vec3 direction, float metres, out vec3 added)
// takes: eye_slices, smoke_grid, smoke_hue, smoke_numbers, smoke_scatter

// What the smoke before a place gives, in xyz, and what it lets through of green, in w. `metres` below 0: all that is there.
vec4 smokeBefore(SmokeSeen smoke, vec3 direction, float metres) {
  return sliceBefore(smoke.whole, smoke.volume, smoke.cells.linear, smoke.map, slicePlace(smoke.map, direction), metres);
}

// What is seen through smoke from anywhere, by the cells of the world and as fine as they are. They are lit for the eye of the map: the glass of its mirror is
// near by and sees them from the same side.
vec3 smokeMarched(SmokeSeen smoke, SmokeCells cells, int steps, vec3 from, vec3 direction, float metres, out vec3 added) {
  added = vec3(0.0);
  vec3 inverse = 1.0 / mix(direction, vec3(1e-6), lessThan(abs(direction), vec3(1e-6)));
  vec3 one = (smoke.low - from) * inverse;
  vec3 other = (smoke.high - from) * inverse;
  vec3 comes = min(one, other);
  vec3 goes = max(one, other);
  float near = max(max(comes.x, comes.y), max(comes.z, 0.0));
  float far = min(min(goes.x, goes.y), goes.z);
  if (metres >= 0.0) far = min(far, metres);
  if (near >= far) return vec3(1.0);

  // steps that grow as the cells do
  float rate = log((far + 4.0) / (near + 4.0)) / float(steps);
  vec3 sun = smoke.sun * (smokeScale * smokeLobe(dot(direction, smoke.toSun), smokeForward));
  vec3 light = vec3(0.0);
  vec3 through = vec3(1.0);
  float begin = near;
  for (int i = 0; i < steps && through.r > 0.004; i++) {
    float end = (near + 4.0) * exp(rate * float(i + 1)) - 4.0;
    vec3 place = from + direction * (0.5 * (begin + end));
    float depth = smoke.evenness * (end - begin) * smokeOfGrid(cells, smoke.density, place, vec4(0.0)).x;
    begin = end;
    if (depth < 1e-4) continue;

    vec4 around = smokeOfGrid(cells, smoke.light, place, vec4(0.0, 0.0, 0.0, 1.0));
    if (smoke.isShaded != 0) around.w *= smokeOfGrid(cells, smoke.things, place, vec4(1.0)).x;
    vec3 thinner = smokeThrough(depth, smoke.unlike);
    vec3 color = smoke.isTinted != 0 ? smokeTint(cells, smoke.tints, place) : vec3(smokeAlbedo);
    light += through * (1.0 - thinner) * color * (around.rgb + sun * around.w);
    through *= thinner;
  }
  added = light / smokeScale;
  return through;
}

// the usual four levels by constants: a march whose loops end at a number of the buffer takes 6 to 13 % more
vec3 smokeAlong(SmokeSeen smoke, vec3 from, vec3 direction, float metres, out vec3 added) {
  SmokeCells cells = smoke.cells;
  if (cells.count > 4) return smokeMarched(smoke, cells, 36, from, direction, metres, added);
  cells.count = 4;
  return smokeMarched(smoke, cells, 24, from, direction, metres, added);
}

// what the smoke on a way lets through, and what it adds, cd/m2
vec3 smokeShare(SmokeSeen smoke, vec3 from, vec3 direction, float metres, out vec3 added) {
  // the map is that of the eye; eyes of a head are nearer to it than the glass of a mirror, and what is beside the displays is not on it
  float across = slicePlace(smoke.map, direction).x;
  bool isOnMap = distance(from, smoke.map.eye) < 0.2 && across > -1.0 && across < float(smoke.map.width) + 1.0;
  if (!isOnMap) return smokeAlong(smoke, from, direction, metres, added);
  vec4 before = smokeBefore(smoke, direction, metres);
  added = before.rgb / smokeScale;
  return smokeOfGreen(before.a, smoke.unlike);
}
