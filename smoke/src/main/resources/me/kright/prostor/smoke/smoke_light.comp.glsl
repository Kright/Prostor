// gives: void main()
// takes: air_light, environment, smoke_grid, smoke_hue, smoke_light_push, smoke_numbers, smoke_reach, smoke_scatter, table

// For each cell what it scatters to the eye, without the sun that was scattered once, in xyz, and the share of the sun that smoke lets through to it, in w.
// The sky from above and from the sides, the ground from below
const vec3 smokeWays[7] = vec3[](vec3(0.0, 1.0, 0.0), vec3(0.87, 0.5, 0.0), vec3(-0.43, 0.5, 0.75), vec3(-0.43, 0.5, -0.75),
                                 vec3(-0.94, -0.33, 0.0), vec3(0.47, -0.33, 0.82), vec3(0.47, -0.33, -0.82));
const float smokeGroundAlbedo = 0.18;

shared vec3 skies[4];
shared vec3 onGround;
// 1: there is smoke between the block and the sun, 2: in the block or beside it
shared uint near;
// of far smoke: the puffs around the block
shared uint around[smokePuffWords];

float densityAt(SmokeData d, vec3 place, int from) {
  for (int level = from; level < d.cells.count; level++) {
    if (smokeLevelShare(d.cells.levels.at[level], place) > 0.0) return smokeOfLevel(d.cells, push.density, level, place).x;
  }
  return 0.0;
}

// The depth on the way from a place, by steps that grow, over cells that grow with them: those less than `coarser` of a step. Towards the sun 12 steps by
// 1.4 over cells of 0.6 are wrong by 0.03 of its light in the shadow of a puff; 9 by 1.6 over cells of 1.2 by 0.15.
float depthTo(SmokeData d, vec3 place, vec3 way, float first, int steps, float growth, float coarser, float farthest) {
  int level = push.level;
  float step = first;
  float gone = 0.0;
  float sum = 0.0;
  for (int i = 0; i < steps && gone < farthest; i++) {
    float length = min(step, farthest - gone);
    while (level < d.cells.count - 1 && d.cells.levels.at[level + 1].cell < step * coarser) level++;
    sum += length * densityAt(d, place + way * (gone + 0.5 * length), level);
    gone += length;
    step *= growth;
  }
  return sum;
}

// Far smoke is finer than its cells, and spread over them a trail would lose its thickness and most of its light. So the puffs around a cell are gathered to one
// ellipsoid of the profile of a puff, with their amount, middle and spread: near the place the depth is that of it, beyond it of the cells.
struct SmokeOwn {
  vec3 middle;
  // 1/m² by directions
  mat3 narrow;
  // the depth of a way through the middle, by `narrow`
  float depth;
};
// of a cell: the puffs are gathered from `sqrt(5)` around, and even smoke has the half of its ellipsoid as deep as 1.19
const float smokeOwnCells = 1.19;

SmokeOwn smokeOwn(SmokeData d, vec3 place, float cell) {
  float amount = 0.0;
  vec3 middle = vec3(0.0);
  // xx, yy, zz and xy, yz, zx
  vec3 squares = vec3(0.0);
  vec3 products = vec3(0.0);
  // as thick as they are: far away they are drawn wider, `PuffRows.widened`
  float metres = distance(place, d.map.eye);
  float wider = 2.0 * d.map.texel * metres * smoothstep(150.0, 300.0, metres);
  for (int word = 0; word < (d.count + 31) / 32; word++) {
    for (uint bits = around[word]; bits != 0u; bits &= bits - 1u) {
      GpuPuff puff = d.puffs.at[32 * word + max(findLSB(bits), 0)];
      vec3 aside = puff.center - place;
      float radius2 = puff.radius * puff.radius;
      float own2 = max(radius2 - wider * wider, 1e-4);
      float share = max(1.0 - dot(aside, aside) / (own2 + 5.0 * cell * cell), 0.0);
      float more = share * share * puff.density * radius2 * puff.radius;
      amount += more;
      middle += more * aside;
      squares += more * (aside * aside + own2 / 9.0);
      products += more * aside * aside.yzx;
    }
  }
  SmokeOwn own;
  amount = max(amount, 1e-9);
  middle /= amount;
  squares = max(squares / amount - middle * middle, 1e-4);
  products = products / amount - middle * middle.yzx;
  mat3 spread = 9.0 * mat3(squares.x, products.x, products.z, products.x, squares.y, products.y, products.z, products.y, squares.z);
  own.middle = place + middle;
  own.narrow = inverse(spread);
  // smoke aside of the place weighs less than that in it
  float weight = max(1.0 - dot(middle, middle) / (5.0 * cell * cell), 0.1);
  own.depth = 16.0 / 15.0 * amount / (weight * weight) / sqrt(max(determinant(spread), 1e-12));
  return own;
}

// from the middle on
float ownDepth(SmokeOwn own, vec3 way) {
  return 0.5 * own.depth / sqrt(max(dot(way, own.narrow * way), 1e-9));
}

// Light is read where the finer level ends, together with the cells beside
bool isRead(SmokeData d, vec3 place) {
  SmokeLevel finer = d.cells.levels.at[push.level - 1];
  vec3 at = (place - finer.corner) / finer.cell;
  vec3 edge = min(at, smokeLevelSize - at);
  if (finer.share == 1.0 && min(edge.x, min(edge.y, edge.z)) > 6.0) return false;
  float cell = d.cells.levels.at[push.level].cell;
  for (int i = 0; i < 8; i++) {
    vec3 beside = vec3(ivec3(i, i >> 1, i >> 2) & 1) - 0.5;
    if (smokeOfLevel(d.cells, push.density, push.level, place + beside * cell).x > 0.0) return true;
  }
  return false;
}

// the mean share of the sun on what is seen of smoke, for the depths of a way through it and from its middle to the sun: between its sides the latter changes evenly
float ownSunlit(float all, float toSun, float cosine) {
  float more = max(1.0 - cosine, 1e-3);
  return clamp(exp(-toSun - 0.5 * cosine * all) * (1.0 - exp(-more * all)) / (more * (1.0 - exp(-all))), 1e-9, 1.0);
}

void main() {
  SmokeData d = push.data.at[0];
  int me = int(gl_LocalInvocationIndex);
  SmokeLevel level = d.cells.levels.at[push.level];
  vec3 middle = level.corner + (vec3(gl_WorkGroupID.xzy) * 4.0 + 2.0) * level.cell;
  ivec3 cell = ivec3(gl_GlobalInvocationID.xzy);
  ivec2 texel = smokeCellTexel(push.level, cell);
  // no smoke before the sun, nor in the block: most of them, and to ask all puffs is dear
  vec2 inSmoke = wayInBox(d.low - 3.5 * level.cell, d.high + 3.5 * level.cell, middle, d.toSun);
  if (inSmoke.x >= inSmoke.y) {
    imageStore(storages[push.target], texel, vec4(0.0, 0.0, 0.0, 1.0));
    if (push.isLamplit != 0) imageStore(storages[push.things], texel, vec4(1.0));
    return;
  }

  if (me == 0) near = 0u;
  barrier();

  uint found = 0u;
  for (int i = me; i < d.count; i += 64) {
    vec3 to = d.puffs.at[i].center - middle;
    float radius = d.puffs.at[i].radius;
    // the cells beside the block as well: a cell is read together with its neighbours
    vec3 aside = max(abs(to) - 3.0 * level.cell, 0.0);
    if (dot(aside, aside) < radius * radius) found |= 3u;
    float along = max(dot(to, d.toSun), 0.0);
    float wide = radius + 3.5 * level.cell;
    if (dot(to, to) - along * along < wide * wide) found |= 1u;
  }
  atomicOr(near, found);
  barrier();

  bool isSmoky = (near & 2u) != 0u;
  if (isSmoky) {
    if (me < 4) skies[me] = skyRadiance(push.below, middle, smokeWays[me], 1.0);
    if (me == 4) onGround = skyIlluminance(push.below, vec3(0.0, 1.0, 0.0));
    barrier();
  }
  bool isFine = smokeIsFar && level.cell > 2.0 && isSmoky;
  if (isFine) {
    for (int word = me; word < (d.count + 31) / 32; word += 64) {
      uint bits = 0u;
      for (int i = 32 * word; i < min(32 * word + 32, d.count); i++) {
        vec3 aside = max(abs(d.puffs.at[i].center - middle) - 4.3 * level.cell, 0.0);
        if (dot(aside, aside) < d.puffs.at[i].radius * d.puffs.at[i].radius) bits |= 1u << (i & 31);
      }
      around[word] = bits;
    }
    barrier();
  }

  vec3 place = smokeCellMiddle(level, cell);
  float first = 0.8 * level.cell;
  if (isFine && !isRead(d, place)) {
    isSmoky = false;
    isFine = false;
  }
  SmokeOwn own;
  float shadow = 1.0;
  if (isFine) {
    shadow = exp(-depthTo(d, place, d.toSun, first, 2, 1.4, 0.6, smokeOwnCells * level.cell));
    own = smokeOwn(d, place, level.cell);
    place = own.middle;
  }
  float gone = isFine ? smokeOwnCells * level.cell : 0.0;
  float toSun = (near & 1u) != 0u ? depthTo(d, place + d.toSun * gone, d.toSun, first, 12, 1.4, 0.6, 1e9) : 0.0;
  float through = exp(-toSun);
  vec3 light = vec3(0.0);
  float things = 1.0;
  if (isSmoky) {
    // a cell under the ground is read together with the one above it: it has the light of a cube that lies on it
    vec3 above = vec3(place.x, max(place.y, d.ground + 0.5 * level.cell), place.z);
    if (push.isLamplit != 0 && d.sun.g > 0.0) things = airSunShare(push.lamps, above, d.toSun, level.cell);
    vec3 sun = smokeIsFar ? d.sun * sunThrough(push.below, above) : d.sun;
    // light that goes in all directions gets through as in a diffusion
    const float slow = 0.75 * (1.0 - smokeForward);
    vec3 ground = smokeGroundAlbedo / smokePi * (things * sun * max(d.toSun.y, 0.0) * exp(-toSun * slow) + onGround);
    float open = 0.0;
    float depths[7];
    for (int i = 0; i < 7; i++) {
      float farthest = i < 4 ? 1e9 : max(place.y - d.ground, 0.0) / -smokeWays[i].y;
      float depth = depthTo(d, place + smokeWays[i] * gone, smokeWays[i], first, 4, 2.3, 1.2, farthest - gone);
      depths[i] = depth;
      open += exp(-depth - (isFine ? 0.34 * ownDepth(own, smokeWays[i]) : 0.0)) / 7.0;
      if (!isFine) light += (i < 4 ? skies[i] : ground) / (7.0 * (1.0 + slow * depth));
    }
    float shut = 1.0 - open;
    // twice at least: once more than what the ways count
    vec3 manyTimes = d.isTinted != 0 ? smokeTint(d.cells, push.tints, place) / smokeAlbedo : vec3(1.0);
    if (push.isLamplit != 0) {
      // each eye has a grid of its own, so a cell knows from where it is seen; the one the eye is in, from all around
      vec3 way = above - d.map.eye;
      float away = length(way);
      way /= max(away, 1e-6);
      float forward = smokeForward * away / (away + 0.3 * level.cell);
      int count = airLampCount(push.lamps, above);
      for (int i = 0; i < count; i++) {
        vec3 towards;
        float metres;
        vec3 lux = airLamp(push.lamps, above, i, level.cell, towards, metres);
        if (max(lux.r, max(lux.g, lux.b)) <= 0.0) continue;
        // 31: the sum of the five steps
        float depth = depthTo(d, above, towards, max(first, metres / 31.0), 5, 2.0, 1.2, metres);
        light += lux * (manyTimes * smokeManyTimes(shut, depth) / (4.0 * smokePi) + exp(-depth) * smokeLobe(dot(way, towards), forward));
      }
    }
    if (isFine) {
      // The mean over three places across it, by what each hides. Against integrals over trails 0.3 to 14 deep, the sun on each side: 14 % rms
      const float across[3] = float[](0.93, 0.487, 0.055);
      vec3 seen = normalize(place - d.map.eye);
      float cosine = dot(seen, d.toSun);
      float all = 2.0 * ownDepth(own, seen);
      float ownToSun = ownDepth(own, d.toSun);
      // 1 for smoke some cells wide, which needs no more than one place in a cell
      float resolved = smoothstep(1.7, 2.3, all / (own.depth * level.cell));
      vec3 sum = vec3(0.0);
      float hidden = 0.0;
      float sunlit = 0.0;
      for (int k = 0; k < 3; k++) {
        float weight = 1.0 - exp(-max(all * across[k], 1e-3));
        float lit = mix(ownSunlit(max(all * across[k], 1e-3), ownToSun * across[k], cosine), max(exp(-ownToSun), 1e-9), resolved);
        float share = mix(0.7 * across[k], 1.0, resolved);
        float openHere = 0.0;
        for (int i = 0; i < 7; i++) {
          float depth = depths[i] + share * ownDepth(own, smokeWays[i]);
          openHere += exp(-depth) / 7.0;
          sum += weight * (i < 4 ? skies[i] : ground) / (7.0 * (1.0 + slow * depth));
        }
        sum += weight * manyTimes * things * sun / (4.0 * smokePi) * smokeManyTimes(1.0 - openHere, toSun - log(lit));
        sunlit += weight * lit;
        hidden += weight;
      }
      // the share in w is a shadow on things as well: what smoke gives more than by it goes to the eye with the rest
      sunlit *= through / hidden;
      through = min(shadow * through, sunlit);
      light += sum / hidden + things * sun * smokeLobe(cosine, smokeForward) * (sunlit - through);
    } else {
      light += manyTimes * things * sun / (4.0 * smokePi) * smokeManyTimes(shut, toSun);
    }
  }
  imageStore(storages[push.target], texel, vec4(min(light * smokeScale, smokeMost), through));
  if (push.isLamplit != 0) imageStore(storages[push.things], texel, vec4(things));
}
