// gives: struct LampRay; LampRay lampRay(LampRow lamp, ivec3 origin, vec3 place)
// takes: candela, places
// from a place to a lamp
struct LampRay {
  vec3 towards;   // unit
  float metres;
  float share;    // lux of a candela on what faces the lamp, 1/m2; 0 from its reach on
  float lens;     // the square of the radius of a disc as large as its lens, m2
};

// origin: of the frame, place: metres from it
LampRay lampRay(LampRow lamp, ivec3 origin, vec3 place) {
  vec3 ray = nearOrigin(lamp.metres, lamp.inside, origin) - place;
  float square = dot(ray, ray);
  float metres = sqrt(square);
  float reached = square / (lamp.reach * lamp.reach);
  float left = max(1.0 - reached * reached, 0.0);
  float lens = mostOf(lensAreas(lamp)) / 3.14159265;
  // a disc gives no more than its cd/m2 allow, however near
  return LampRay(ray / max(metres, 1e-9), metres, left * left / max(square + lens, 1e-9), lens);
}
