// gives: void main()
// takes: smoke_cabin, smoke_density_push, smoke_grid, smoke_numbers, table
// The extinction of a cell, 1/m. A group is a block of cells and finds the puffs that reach it.
shared uint found[smokePuffWords];

void main() {
  SmokeData d = push.data.at[0];
  SmokeLevel level = d.cells.levels.at[push.level];
  ivec3 cell = ivec3(gl_GlobalInvocationID.xzy);
  ivec2 texel = smokeCellTexel(push.level, cell);
  // A puff finer than the cells is widened, or it would be seen or not by where it stands between them. With 1.6 cells the sum over them is its amount
  // to 1 %, with 1.2 to 4 %; the finest level is kept sharp.
  float blur = (push.level == 0 ? 1.2 : 1.6) * level.cell;

  vec3 low = level.corner + vec3(gl_WorkGroupID.xzy) * 4.0 * level.cell;
  vec3 high = low + 4.0 * level.cell;
  if (any(lessThan(high + blur, d.low)) || any(greaterThan(low - blur, d.high))) {
    imageStore(storages[push.target], texel, vec4(0.0));
    if (d.isTinted != 0) imageStore(storages[push.tints], texel, vec4(0.0));
    return;
  }

  int words = (d.count + 31) / 32;
  for (int word = int(gl_LocalInvocationIndex); word < words; word += 64) {
    uint bits = 0u;
    for (int i = 32 * word; i < min(32 * word + 32, d.count); i++) {
      vec3 aside = d.puffs.at[i].center - clamp(d.puffs.at[i].center, low, high);
      float radius = d.puffs.at[i].radius;
      if (dot(aside, aside) < radius * radius + blur * blur) bits |= 1u << (i & 31);
    }
    found[word] = bits;
  }
  barrier();

  vec3 place = smokeCellMiddle(level, cell);
  float density = 0.0;
  vec3 tint = vec3(0.0);
  for (int word = 0; word < words; word++) {
    for (uint bits = found[word]; bits != 0u; bits &= bits - 1u) {
      // not below 0: llvmpipe reads for those too who have no bits left
      GpuPuff puff = d.puffs.at[32 * word + max(findLSB(bits), 0)];
      float radius = sqrt(puff.radius * puff.radius + blur * blur);
      vec3 aside = place - puff.center;
      float inside = 1.0 - dot(aside, aside) / (radius * radius);
      float narrower = puff.radius / radius;
      if (inside <= 0.0) continue;
      float more = puff.density * narrower * narrower * narrower * inside * inside;
      density += more;
      tint += more * unpackUnorm4x8(uint(puff.color)).rgb;
    }
  }
  // a wall of a cabin goes through a cell: the share of it that is outside
  float open = 1.0;
  for (int i = 0; i < d.cabinCount; i++) open *= clamp(0.5 - cabinDepth(d.cabins.at[i], place) / level.cell, 0.0, 1.0);
  imageStore(storages[push.target], texel, vec4(open * density));
  if (d.isTinted != 0) imageStore(storages[push.tints], texel, open * vec4(tint, density));
}
