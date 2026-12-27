// gives: struct CloudMarch; struct CloudRay; struct CloudSeen; CloudMarch cloudMarchFrom(CloudField c, CloudRay ray, float metres)
// gives: CloudRay cloudRay(CloudField c, vec3 direction, float from, float texel)
// gives: CloudSeen cloudsAlong(CloudField c, vec3 direction, int steps, float texel, float reach); CloudSeen cloudsHigh(CloudField c, vec3 direction, float texel)
// gives: float cloudFarShare(float reach, float metres); vec2 cloudSpan(CloudField c, SkyPlanet p, float height, float rise)
// gives: void cloudStep(CloudField c, CloudRay ray, float longOne, float share, inout CloudMarch m)
// takes: air, air_tables, cloud_look, cloud_shape, cloud_ways, sky_numbers

// What an eye at `c.from` sees of clouds in a direction. light: cd/m2 without the air before them; through: the share of what is behind; metres: how far they are, in the
// mean, and spread: how much nearer and farther. texel: radians that a texel covers.
struct CloudSeen { vec3 light; float through; float metres; float spread; };

// How much deeper light may go before what it finds there is computed again. For who is near clouds it is anew at each step: a thin veil before a thick cloud gave it its
// light, up to a hard line
const float cloudSameLight = 0.45;

struct CloudLight { vec3 sun; vec3 toSun; vec3 sky; vec3 ground; };

// Of the light that goes up from under a height, how much the air above it sends back: more of the blue
vec3 cloudAirAbove(SkyPlanet p, float height) {
  vec3 depth = vec3(0.0);
  for (int i = 0; i < skyLayers; i++) {
    SkyLayer layer = p.layers[i];
    depth += layer.scattering * (layer.scaleHeight * exp(-height / layer.scaleHeight) * (1.0 - layer.forward));
  }
  return depth / (1.0 + depth);
}

// rise: of the sun, seen from the clouds
CloudLight cloudLightAt(CloudField c, SkyData sky, vec3 direction, float height, float rise) {
  SkyPlanet planet = sky.eye.planet;
  vec3 level = clear_skyIlluminance(c.sky, vec3(0.0, 1.0, 0.0));
  CloudLight light;
  light.sun = c.sun * skyTransmittance(planet, sky.eye.transmittance, sky.eye.linear, height, rise) * airDiscAbove(planet, height, rise, planet.sunRadius);
  light.toSun = normalize(vec3(c.toSun.x, rise, c.toSun.z));
  // a cover is brighter from above than the ground, and the air over it too, by the light it gets back
  vec3 more = c.cover * max(cloudReflects - planet.ground, 0.0) * (light.sun * max(rise, 0.0) + level) * cloudAirAbove(planet, height);
  // the side that is turned to the eye, under a cover the top
  light.sky = (clear_skyIlluminance(c.sky, normalize(vec3(0.0, 0.7 + c.cover, 0.0) - 0.6 * direction)) + more) / skyPi;
  light.ground = (c.light * max(c.toLight.y, 0.0) + level) * (1.0 - 0.75 * c.cover) * planet.ground / skyPi;
  return light;
}

const float cloudSunRadius = 0.0047;   // of the sun and of the moon, radians

// in steps of 1, 1.7, 1.7^2... of the first, written out: a loop would wait for each
float cloudToSun(CloudField c, vec2 at, float up, float first, vec3 toSun, float within) {
#define CLOUD_STEP(middle, wide) (wide) * first * cloudShade(c, at + toSun.xz * ((middle) * first), up + toSun.y * (middle) * first, (wide) * first, within)
  float sum = CLOUD_STEP(0.5, 1.0) + CLOUD_STEP(1.85, 1.7) + CLOUD_STEP(4.15, 2.9) + CLOUD_STEP(8.05, 4.9) + CLOUD_STEP(14.7, 8.4) + CLOUD_STEP(26.0, 14.2);
#undef CLOUD_STEP
  float gone = 33.1 * first;
  // of the disc: from over the horizontal its light comes through all that stands there, from under it along the bases
  float share = smoothstep(cloudSunRadius, -cloudSunRadius, toSun.y);
  float above = share < 1.0 ? cloudOtherDepth(c.cover) * cloudOthers(c, up, max(toSun.y, 1e-4), gone) : 0.0;
  if (share == 0.0) return sum + above;

  float below = cloudDepthBelow(c.cover, cloudOthers(c, up, min(toSun.y, -1e-4), gone));
  // as light that is scattered often sees a depth
  return sum + (1.0 / mix(1.0 / (1.0 + 0.11 * above), 1.0 / (1.0 + 0.11 * below), share) - 1.0) / 0.11;
}

// Metres to where a ray comes into the layer and to where it leaves it; the first is not less than the second where it meets none. Of a ray that leaves it downwards
// and comes back from behind the horizon the first part alone
vec2 cloudSpan(CloudField c, SkyPlanet p, float height, float rise) {
  float top = c.base + c.thickness;
  if (rise > 0.0) return vec2(height < c.base ? cloudWayTo(p, height, rise, c.base) : 0.0, height < top ? cloudWayTo(p, height, rise, top) : 0.0);

  float along = -(p.radius + height) * rise;
  float toBase = along * along + airHorizon2(p, c.base) - airHorizon2(p, height);
  float toTop = along * along + airHorizon2(p, top) - airHorizon2(p, height);
  // from under the layer it is met behind the lowest place of the ray, if that is not under the ground
  if (height < c.base) return along * along < airHorizon2(p, height) ? along + sqrt(vec2(toBase, toTop)) : vec2(0.0);
  if (height > top && toTop <= 0.0) return vec2(0.0);

  float near = height > top ? (airHorizon2(p, height) - airHorizon2(p, top)) / (along + sqrt(toTop)) : 0.0;
  return vec2(near, toBase > 0.0 ? (airHorizon2(p, height) - airHorizon2(p, c.base)) / (along + sqrt(toBase)) : along + sqrt(max(toTop, 0.0)));
}

// How much of the clouds at a distance is in the picture of far ones, the rest is in that of near ones. reach: metres, where the near ones end; 0 for none
float cloudFarShare(float reach, float metres) {
  return smoothstep(0.55 * reach, reach + 1e-3, metres);
}

// What does not change along a ray. from: metres to where the march begins; within: 0 for an eye outside, 1 for one in the thick of a cloud
struct CloudRay { SkyPlanet planet; CloudLight light; vec3 direction; float height; float cosine; float texel; float within; };

CloudRay cloudRay(CloudField c, vec3 direction, float from, float texel) {
  SkyData sky = SkyDataRef(c.sky).at[0];
  SkyPlanet planet = sky.eye.planet;
  float height = max(sky.eye.originHeight + c.from.y, 0.5);
  float cosine = dot(direction, c.toSun);
  float there = height < c.base && direction.y > 0.0 ? c.base : clamp(airHeightAt(planet, height, direction.y, from), c.base, c.base + c.thickness);
  CloudLight light = cloudLightAt(c, sky, direction, c.base + 0.4 * c.thickness, airRiseAt(planet, height, c.toSun.y, from, cosine, there));
  float within = c.isUp != 0 ? cloudShade(c, c.from.xz + vec2(c.shiftX, c.shiftZ), height - c.base, 60.0, 0.0) / cloudDense : 0.0;
  return CloudRay(planet, light, direction, height, cosine, texel, within);
}

// How far a march has come: t: metres; before: how far inside, there; shortOnes: steps to go before a long one is tried; same: how much deeper `source` is good for;
// seen: its metres and spread are sums, by `weight`
struct CloudMarch { float t; float before; int shortOnes; float same; vec3 source; float weight; CloudSeen seen; };

CloudMarch cloudMarchFrom(CloudField c, CloudRay ray, float metres) {
  float before = -1.0;
  // it may begin in the middle of a cloud
  if (c.isUp != 0) {
    vec2 at = c.from.xz + ray.direction.xz * metres + vec2(c.shiftX, c.shiftZ);
    before = cloudInside(c, at, airHeightAt(ray.planet, ray.height, ray.direction.y, metres) - c.base, max(8.0, 1.6 * ray.texel * metres));
  }
  return CloudMarch(metres, before, 0, 0.0, vec3(0.0), 0.0, CloudSeen(vec3(0.0), 1.0, 0.0, 0.0));
}

// One step on. longOne: metres of a step where nothing is, a quarter of it is one inside; share: of the clouds that are there
void cloudStep(CloudField c, CloudRay ray, float longOne, float share, inout CloudMarch m) {
  if (m.shortOnes == 0) {
    vec2 at = c.from.xz + ray.direction.xz * (m.t + longOne) + vec2(c.shiftX, c.shiftZ);
    if (!cloudMayBe(c, at, airHeightAt(ray.planet, ray.height, ray.direction.y, m.t + longOne) - c.base, longOne)) {
      m.t += longOne;
      m.before = -1.0;
      return;
    }
    m.shortOnes = 4;
  }
  float metres = 0.25 * longOne;
  m.t += metres;
  m.shortOnes--;
  vec2 at = c.from.xz + ray.direction.xz * m.t + vec2(c.shiftX, c.shiftZ);
  float up = airHeightAt(ray.planet, ray.height, ray.direction.y, m.t) - c.base;
  float detail = max(0.6 * metres, 1.6 * ray.texel * m.t);
  float inside = cloudInside(c, at, up, detail);
  float mean = share * cloudMean(m.before, inside);
  float within = ray.within * exp(-m.t / cloudAround);
  if (within > 0.01 && mean > 0.0) mean *= mix(1.0, cloudUnevenAt(c, at, up, detail), within);
  // to the middle of what is inside
  float edge = (m.before < 0.0) != (inside < 0.0) ? m.before / (m.before - inside) : 0.0;
  float back = metres * (m.before < 0.0 ? 0.5 * (1.0 - edge) : inside < 0.0 ? 1.0 - 0.5 * edge : 0.5);
  m.before = inside;
  if (mean <= 0.0) return;

  m.shortOnes = max(m.shortOnes, 1);
  if (m.same <= 0.0) {
    at -= ray.direction.xz * back;
    up -= airRiseAt(ray.planet, ray.height, ray.direction.y, m.t, 1.0, up + c.base) * back;
    float top = max(cloudTop(c, at), 1.0);
    // inside a cloud light that is scattered often comes from there, so it is lighter towards the sun and the top; what a cloud looks like from outside has that in its numbers
    float ahead = within * cloudForgets;
    float from = up + ray.direction.y * ahead / cloudDense;
    float toSun = cloudToSun(c, at, up, 14.0 + 0.3 * detail, ray.light.toSun, within);
    m.source = cloudSource(ray.light.sun, ray.light.sky, ray.light.ground, ray.cosine, toSun, max(toSun - ray.cosine * ahead, 0.0),
      max(top - from, 0.0) * cloudDense, max(from, 0.0) * cloudDense, clamp(from / top, 0.0, 1.0));
    m.same = c.isUp != 0 ? 0.0 : cloudSameLight;
  }
  m.same -= mean * metres;
  float left = exp(-mean * metres);
  float gives = m.seen.through * (1.0 - left);
  m.seen.light += gives * m.source;
  m.seen.metres += gives * m.t;
  m.seen.spread += gives * m.t * m.t;
  m.weight += gives;
  m.seen.through *= left;
  if (m.seen.through < 0.008) m.seen.through = 0.0;
}

// reach: that of `cloudFarShare`
CloudSeen cloudsAlong(CloudField c, vec3 direction, int steps, float texel, float reach) {
  CloudSeen seen = CloudSeen(vec3(0.0), 1.0, 0.0, 0.0);
  if (c.cover <= 0.0 || (c.isUp == 0 && direction.y <= 0.0002)) return seen;

  SkyEye eye = SkyDataRef(c.sky).at[0].eye;
  vec2 span = cloudSpan(c, eye.planet, max(eye.originHeight + c.from.y, 0.5), direction.y);
  float near = max(span.x, 0.55 * reach);
  float far = min(span.y, span.x + 40000.0);
  if (near >= far) return seen;

  CloudRay ray = cloudRay(c, direction, near, texel);
  CloudMarch m = cloudMarchFrom(c, ray, near);
  for (int i = 0; i < (c.isUp != 0 ? 8 : 3) * steps && m.t < far && m.seen.through > 0.0; i++) {
    cloudStep(c, ray, max(m.t / float(steps), 32.0), cloudFarShare(reach, m.t), m);
  }
  seen = m.seen;
  if (m.weight > 0.0) {
    seen.metres /= m.weight;
    seen.spread = sqrt(max(seen.spread / m.weight - seen.metres * seen.metres, 0.0));
  }
  return seen;
}

// the thin layer, which has no thickness
CloudSeen cloudsHigh(CloudField c, vec3 direction, float texel) {
  CloudSeen seen = CloudSeen(vec3(0.0), 1.0, 0.0, 0.0);
  SkyData sky = SkyDataRef(c.sky).at[0];
  SkyPlanet planet = sky.eye.planet;
  float height = max(sky.eye.originHeight + c.from.y, 0.5);
  if (direction.y <= 0.0002 || c.highCover <= 0.0 || c.highOpacity <= 0.0 || height >= c.highBase) return seen;

  seen.metres = cloudWayTo(planet, height, direction.y, c.highBase);
  vec2 at = c.from.xz + direction.xz * seen.metres + vec2(c.highShiftX, c.highShiftZ);
  float depth = cloudHighDepth(cloudMap(c, at / cloudHighTile, log2(max(seen.metres * texel / max(direction.y, 0.02) * cloudMapSide / cloudHighTile, 1.0))), c.highCover);
  if (depth <= 0.0) return seen;

  float cosine = dot(direction, c.toSun);
  CloudLight light = cloudLightAt(c, sky, direction, c.highBase, airRiseAt(planet, height, c.toSun.y, seen.metres, cosine, c.highBase));
  float share = c.highOpacity * (1.0 - exp(-depth / max(airRiseAt(planet, height, direction.y, seen.metres, 1.0, c.highBase), 0.06)));
  seen.light = share * cloudHighSource(light.sun, light.sky, light.ground, cosine);
  seen.through = 1.0 - share;
  return seen;
}
