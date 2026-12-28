vec3 moved(VertexPoint at, StoneOwn own) {
  if (own.isThinned == 0) return at.place;
  ObjectPlace stand = push.places.at[at.object];
  vec3 foot = nearOrigin(stand.metres, stand.inside, at.origin);
  return foot + (at.place - foot) * sizeAfar(own.eye, vec2(at.origin.xz) + foot.xz, stand.scale);
}
