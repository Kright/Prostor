// gives: void main()
// takes: eye_slices, smoke_grid, smoke_ways_push, table
// The light of the cells, and in w the share of the sun with the shadows of things in it, by direction and distance, so that a column needs one fetch for a slice and not 4 to 16.
void main() {
  SmokeData d = push.data.at[0];
  ivec3 texel = ivec3(gl_GlobalInvocationID);
  ivec2 tile = ivec2(d.map.width, d.map.height) / 4;
  // the last groups reach over the edge of the tile, into the next slice
  if (texel.x >= tile.x || texel.y >= tile.y) return;

  vec3 way = sliceWay(d.map, (vec2(texel.xy) + 0.5) * 4.0);
  float near = sliceBegins(d.map, float(texel.z));
  float far = sliceBegins(d.map, float(texel.z) + 1.0);
  float metres = sliceBegins(d.map, float(texel.z) + 0.5);
  vec3 place = d.map.eye + way * metres;
  float beside = d.map.texel * 8.0 * metres + 1.5 * (far - near);
  if (any(lessThan(place, d.low - beside)) || any(greaterThan(place, d.high + beside))) return;
  // The light of a slice is that of the smoke in it: above smoke cells are not lit, and beside the fine ones there are coarse ones, whose squares are seen.
  vec2 smoky = clamp(wayInBox(vec3(d.low.x, max(d.low.y, d.ground), d.low.z), d.high, d.map.eye, way), near, far);
  if (smoky.x < smoky.y) {
    near = smoky.x;
    far = smoky.y;
    place = d.map.eye + way * (0.5 * (near + far));
  }

  if (push.isLamplit == 0) {
    imageStore(storages[push.target], sliceTexel(tile, texel.xy, texel.z), smokeOfGrid(d.cells, push.light, place, vec4(0.0, 0.0, 0.0, 1.0)));
    return;
  }
  // the light at a lamp is much finer than a slice
  const int parts = 3;
  vec4 light = vec4(0.0);
  for (int i = 0; i < parts; i++) {
    vec3 at = d.map.eye + way * mix(near, far, (float(i) + 0.5) / float(parts));
    light += smokeOfGrid(d.cells, push.light, at, vec4(0.0, 0.0, 0.0, 1.0)) / float(parts);
  }
  light.w *= smokeOfGrid(d.cells, push.things, place, vec4(1.0)).x;
  imageStore(storages[push.target], sliceTexel(tile, texel.xy, texel.z), light);
}
