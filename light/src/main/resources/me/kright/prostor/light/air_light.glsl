// gives: int airLampCount(uvec2 light, vec3 place); vec3 airLamp(uvec2 light, vec3 place, int i, float cell, out vec3 towards, out float metres)
// gives: float airSunShare(uvec2 light, vec3 place, vec3 towards, float cell)
// takes: candela, lamp_grid, lamp_list, lamp_ray, lamp_shadow, light_numbers, sun_shadow
// Shadows of a cube are asked for at places strewn over it: with one the edge of a shadow that moves goes from cell to cell by jumps.
const int airPlaces = 8;

vec3 airPlace(vec3 place, int i, float cell) {
  return place + cell * (fract(0.5 + float(i) * vec3(0.8192, 0.6710, 0.5497)) - 0.5);
}

// how many lamps may shine into a place in the air
int airLampCount(uvec2 light, vec3 place) {
  LampList list = lampListAt(light);
  return lampsHere(list, 0, place).count + lampsHere(list, 1, place).count;
}

// The lux of lamp `i` of them on what faces it, the mean over a cube with a side of `cell`; towards: a unit vector to the lamp, `metres` away.
vec3 airLamp(uvec2 light, vec3 place, int i, float cell, out vec3 towards, out float metres) {
  LampList list = lampListAt(light);
  LampsHere here = lampsHere(list, 0, place);
  int at = i;
  if (i >= here.count) {
    at -= here.count;
    here = lampsHere(list, 1, place);
  }
  // llvmpipe reads for threads that have no lamp too
  int number = here.count == 0 ? 0 : clamp(lampOf(here, clamp(at, 0, here.count - 1)), 0, max(list.count - 1, 0));
  LampRow lamp = list.lamps.at[number];
  LampRay ray = lampRay(lamp, list.origin, place);
  towards = ray.towards;
  metres = ray.metres;
  // the mean of 1 / d2 over a ball as large as the cube, around the lamp
  float share = min(ray.share, 7.8 / (cell * cell));
  if (share <= 0.0) return vec3(0.0);

  vec3 lux = share * candela(lamp, -ray.towards, cell / max(ray.metres, 0.5 * cell));
  if (max(lux.r, max(lux.g, lux.b)) <= 0.0) return vec3(0.0);
  if (number >= list.mapped) return lux;
  float lit = 0.0;
  for (int k = 0; k < airPlaces; k++) lit += lampShareBy(list, shadowInAir, number, airPlace(place, k, cell), vec3(0.0));
  return lux * lit / float(airPlaces);
}

// The share of the first light of the sky at a cube with a side of `cell`. It is asked for a little nearer to the light: the ground under a cube is lit.
float airSunShare(uvec2 light, vec3 place, vec3 towards, float cell) {
  LampList list = lampListAt(light);
  if (list.sunLight != 0) return 1.0;
  SunRow sun = sunRowAt(list.sun);
  float lit = 0.0;
  for (int k = 0; k < airPlaces; k++) lit += sunShareBy(sun, shadowInAir, airPlace(place, k, cell) + towards * 0.2 * cell, vec3(0.0));
  return lit / float(airPlaces);
}
