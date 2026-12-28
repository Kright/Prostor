// gives: int airLampCount(uvec2 light, vec3 place); vec3 airLamp(uvec2 light, vec3 place, int i, float cell, out vec3 towards, out float metres)
// gives: float airSunShare(uvec2 light, vec3 place, vec3 towards, float cell)
// takes: candela, lamp_grid, lamp_list, lamp_ray, lamp_shadow, light_numbers, sun_shadow
// Shadows of a cube are asked for at places strewn over it: with one the edge of a shadow that moves goes from cell to cell by jumps.
const int airPlaces = 8;

// The radius of the ball a lamp near by is asked for, in cells: with 1.1 the light still has the corners of the cells, and by less it depends on where in its cell the lamp is
const float airBall = 1.4;

vec3 airPlace(vec3 place, int i, float cell) {
  return place + cell * (fract(0.5 + float(i) * vec3(0.8192, 0.6710, 0.5497)) - 0.5);
}

// how many lamps may shine into a place in the air
int airLampCount(uvec2 light, vec3 place) {
  LampList list = lampListAt(light);
  return lampsHere(list, 0, place).count + lampsHere(list, 1, place).count;
}

// The lux near a lamp or around it, where it differs much, by the square of the distance and by the edge of the beam: the mean over a soft ball,
// `(1 - r2 / R2)2`. A part of the beam gives it as much as it goes metres through it, wherever those are, so nothing is lost or jumps as the lamp goes from cell to cell,
// and what is behind a lamp gets no more than the ball reaches ahead of it.
vec3 luxNearLamp(LampList list, int number, LampRow lamp, vec3 place, vec3 toLamp, float cell) {
  float radius = airBall * cell;
  float square = radius * radius;
  vec3 sum = vec3(0.0);
  // of four parts: a shadow for each part costs more than all the rest
  vec3 lux = vec3(0.0);
  vec4 middle = vec4(0.0);
  for (int k = 0; k < beamParts; k++) {
    float width;
    vec4 part = beamPart(lamp, k, width);
    vec3 direction = part.xyz;
    // metres along the way from the lamp, 0 where it is nearest to the middle of the ball
    float nearest = -dot(toLamp, direction);
    vec3 aside = toLamp + direction * nearest;
    float most = 1.0 - dot(aside, aside) / square;
    float far = radius * sqrt(max(most, 0.0));
    float near = max(-nearest, -far);
    if (near < far) {
      vec2 ends = vec2(near, far);
      vec2 passed = ends * (most * most - ends * ends / square * (2.0 / 3.0 * most - 0.2 * ends * ends / square));
      float metres = nearest + 0.5 * (near + far);
      vec3 at = place + toLamp + direction * metres;
      vec3 more = (passed.y - passed.x) * metres * metres * lampRay(lamp, list.origin, at).share * part.w * candela(lamp, direction, width);
      lux += more;
      middle += more.g * vec4(at, 1.0);
    }
    if ((k & 3) == 3 && middle.w > 0.0) {
      sum += number < list.mapped ? lux * lampShareBy(list, shadowInAir, number, middle.xyz / middle.w, vec3(0.0)) : lux;
      lux = vec3(0.0);
      middle = vec4(0.0);
    }
  }
  // all of the ball: 32 pi / 105 of its radius cubed
  return sum / (0.9574 * radius * square);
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
  // as long as the parts of the beam are not farther from each other than the ball is wide
  float size = beamPartSize(lamp);
  if (size > 0.0 && metres < cell * min(3.0, airBall / sqrt(size))) return luxNearLamp(list, number, lamp, place, towards * metres, cell);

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
