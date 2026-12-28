layout(push_constant) uniform Push { GatherPush push; };

// sides: bits of the mask, see `rayMaskOf`
void put(int i, ObjectBounds bounds, int version, uint sides) {
  uvec2 structure = push.bottoms.at[version].address;
  if (structure == uvec2(0)) return;
  // without holes: llvmpipe looks for what stands behind one in a wrong place
  int place = atomicAdd(push.count.at[0], 1);
  if (place >= push.room) return;

  ObjectPlace stand = push.places.at[i];
  mat3 axes = stand.scale * mat3(turned(stand.rotor, vec3(1, 0, 0)), turned(stand.rotor, vec3(0, 1, 0)), turned(stand.rotor, vec3(0, 0, 1)));
  vec3 at = nearOrigin(stand.metres, stand.inside, push.origin);
  VulkanStructureInstance made;
  made.placement = transpose(mat4x3(axes[0], axes[1], axes[2], at));
  made.indexAndMask = uint(i) | sides << 24;
  made.offsetAndFlags = uint(version | push.kinds.at[bucketOf(bounds)]);
  made.structure = structure;
  push.instances.at[place] = made;
}

void main() {
  int i = objectNumber();
  if (i >= push.objects) return;
  ObjectBounds bounds = push.bounds.at[i];
  if (firstVersionOf(bounds) == 0 || push.kinds.at[bucketOf(bounds)] == 0 || (viewKindsOf(bounds) & rayKind) == 0) return;
  vec3 center = nearOrigin(bounds.metres, bounds.inside, push.origin);
  if (length(center - push.eye) - bounds.radius > push.metres) return;

  ChosenVersion chosen = push.chosen.at[i];
  // who has one sample sees the version that holds the most of them
  int whole = versionOf(shownWith(chosen, 1));
  if (whole == 0) return;
  if (!isBetweenVersions(chosen)) {
    put(i, bounds, whole, 0xffu);
    return;
  }
  int finer = versionOf(chosen);
  put(i, bounds, finer, rayMaskOf(sideOfFiner) | (whole == finer ? rayMaskOf(sideOfWhole) : 0u));
  put(i, bounds, finer + 1, rayMaskOf(sideOfCoarser) | (whole != finer ? rayMaskOf(sideOfWhole) : 0u));
}
