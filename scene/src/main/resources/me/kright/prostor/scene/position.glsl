// gives: vec3 scenePosition(ObjectPlace stand, vec3 inMesh, ivec3 origin)
// takes: places

// The one place where a vertex gets its position in the scene, for all passes: metres from the origin of the frame.
vec3 scenePosition(ObjectPlace stand, vec3 inMesh, ivec3 origin) {
  return nearOrigin(stand.metres, stand.inside + turned(stand.rotor, stand.scale * inMesh), origin);
}
