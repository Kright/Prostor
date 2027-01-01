// A strip between the border of a plot and the drawn ground, which is as coarse as its window and ends some way off. The border itself stays where the mesh has it, straight between the corners of `Plot.border`.
// uv.x: the row, from the inside to the outside, and beside it, by `rimHighest`, how much higher than the border the land is where the row lies in a strip without room: in the places of the mesh that would throw a shadow
// uv.y: metres to which it may be wide. normal: along the ground, from the plot
vec3 moved(VertexPoint at, GroundPaint own) {
  GroundViewAt view = own.view;
  int row = int(round(at.uv.x));
  vec2 p = vec2(at.origin.xz) + at.place.xz;
  float far = groundDistance(view, p);
  if (row == rimBorder || far >= view.at[0].reaches[groundLevels - 1]) return at.place;
  int level = groundLevel(view, far);
  float texel = groundTexel(level) * (1.0 + groundSlide(view, far, level));
  vec2 away = normalize(at.normal.xz);
  // Under what the program draws, for its corners are others, and so are those of a coarser version: a slit between two chords. No deeper, or it hangs into the water and is mirrored there
  if (row == rimFoot) return at.place - vec3(away.x, 1.0, away.y) * (0.25 + 0.06 * texel);
  // up through the ground and down on the other side: from neither is there a gap. So flat that a low sun lights it as the ground
  float wide = min(rimWide * rimFlat * texel, at.uv.y) / (row == rimCrest ? rimFlat : 1.0);
  float height = heightAt(view, p + away * wide) + (row == rimCrest ? 0.02 : -0.03) * texel - float(at.origin.y);
  // Between two sides of a plot, or two plots, that are too near for the ground to be drawn there each strip follows the land to a bit over the middle and hangs down from there: where the two are not alike high
  // that closes the step. The ground of the windows may be metres higher than the land, a wall before the plot
  float room = smoothstep(plotGap - 0.25, plotGap, at.uv.y / texel);
  if (room < 1.0) {
    height = mix(at.place.y + (at.uv.x - float(row)) * rimHighest - (row == rimCrest ? 0.0 : 1.0) * at.uv.y, height, room);
    wide = mix((row == rimCrest ? 1.0 : 1.1) * rimMeets * at.uv.y, wide, room);
  }
  return vec3(at.place.x + away.x * wide, height, at.place.z + away.y * wide);
}
