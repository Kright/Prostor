// gives: vec3 sunMapsAt(uvec2 light, vec3 place); int lampsAt(uvec2 light, vec3 place)
// takes: lamp_grid, lamp_list, precise_box, sun_shadow

// x: the number of the level times its share, over the levels that are mixed; y: the share of precise boxes; z: of no map
vec3 sunMapsAt(uvec2 light, vec3 place) {
  LampList list = lampListAt(light);
  if (list.sunLight < 0) return vec3(0.0, 0.0, 1.0);

  SunRow sun = sunRowAt(list.sun);
  float left = 1.0;
  for (int i = 0; i < sun.boxCount; i++) left -= left * shareInBox(sun.boxes.at[i].x, sun.boxes.at[i].y, sun.boxes.at[i].z, sun.boxes.at[i].halfSize, place);
  float ofBoxes = 1.0 - left;
  float levels = 0.0;
  for (int i = 0; i < sun.levels && left > 0.0; i++) {
    float share = left * shareInLevel(sun, sun.rows.at[i], placeInLevel(sun.rows.at[i], place));
    levels += share * float(i);
    left -= share;
  }
  return vec3(levels, ofBoxes, left);
}

// those of the cell a place is in, that stand and that move; which of them shine there is found one by one
int lampsAt(uvec2 light, vec3 place) {
  LampList list = lampListAt(light);
  return lampsHere(list, 0, place).count + lampsHere(list, 1, place).count;
}
