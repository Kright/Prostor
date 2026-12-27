layout(push_constant) uniform Push { GatherPush push; };

bool isBuilt(int version) { return push.bottoms.at[version].structure != uvec2(0); }

bool isEnd(int version) { return isinf(push.versions.at[version].error); }

// the version itself, else a coarser one, else a finer one; -1 for none
int builtNear(int version, int first) {
  for (int coarser = version; !isEnd(coarser); coarser++) if (isBuilt(coarser)) return coarser;
  for (int finer = version - 1; finer >= first; finer--) if (isBuilt(finer)) return finer;
  return -1;
}

void ask(int version) {
  bool isFirst = atomicExchange(push.stamps.at[version], push.time) != push.time;
  if (!isFirst || isBuilt(version)) return;
  int place = atomicAdd(push.answer.at[missingWord], 1);
  if (place < mostMissing) push.answer.at[headerWords + place] = version;
}

void main() {
  int i = objectNumber();
  if (i >= push.objects) return;
  ObjectBounds bounds = push.bounds.at[i];
  int first = firstVersionOf(bounds);
  int kind = push.kinds.at[bucketOf(bounds)];
  if (first == 0 || kind == 0 || (viewKindsOf(bounds) & rayKind) == 0) return;
  vec3 center = nearOrigin(bounds.metres, bounds.inside, push.origin);
  if (length(center - push.eye) - bounds.radius > push.metres) return;

  // one sample: a ray meets the version that holds the most of them
  int wanted = versionOf(shownWith(push.chosen.at[i], 1));
  if (wanted == 0) return;
  ask(wanted);
  // what is not built yet is counted too: the room is right when it is
  atomicAdd(push.answer.at[thingsWord], 1);
  int version = builtNear(wanted, first);
  if (version < 0) return;
  // without holes: llvmpipe looks for what stands behind one in a wrong place
  int place = atomicAdd(push.answer.at[instancesWord], 1);
  if (place >= push.room) return;

  ObjectPlace stand = push.places.at[i];
  mat3 axes = stand.scale * mat3(turned(stand.rotor, vec3(1, 0, 0)), turned(stand.rotor, vec3(0, 1, 0)), turned(stand.rotor, vec3(0, 0, 1)));
  vec3 at = nearOrigin(stand.metres, stand.inside, push.origin);
  VulkanStructureInstance made;
  made.placement = transpose(mat4x3(axes[0], axes[1], axes[2], at));
  made.indexAndMask = uint(i) | 0xffu << 24;
  made.offsetAndFlags = uint(version | kind);
  made.structure = push.bottoms.at[version].structure;
  push.instances.at[place] = made;
}
