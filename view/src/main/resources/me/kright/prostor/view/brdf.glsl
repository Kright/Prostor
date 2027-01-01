// gives: struct Reflector; Reflector reflectorOf(vec3 color, float metallic, float specular, float roughness, vec3 normal, vec3 toEye)
// gives: float widenedRoughness(float roughness, vec3 turnX, vec3 turnY); vec3 reflectedLight(Reflector r, vec3 toLight)
// gives: vec3 reflectedSky(Reflector r, vec3 mirrored, vec3 illuminance); const float leastRoughness; Reflector withRoughBase(Reflector r, float diffuseRoughness)
// gives: Reflector withLightThrough(Reflector r, float share, vec3 tint); vec3 litSide(Reflector r, vec3 triangle, vec3 toLight); vec3 skyThrough(Reflector r, vec3 illuminance); bool letsThrough(Reflector r)
// gives: vec3 normalInLight(Reflector r, vec3 toLight)

// What a surface makes of light: GGX with the height-correlated visibility and Schlick's reflection, over a base of Lambert or a rough one. Light that
// meets several facets is given back, the base gets what the facets have left: a white surface under a uniform sky is exactly as bright as the sky.

const float brdfPi = 3.14159265;
const float leastRoughness = 0.045;    // the narrowest lobe whose peak a float still has
const float leastCosine = 0.001;
const float dielectricF0 = 0.04;

// a surface seen from one side: all that does not depend on where a light is
struct Reflector {
  vec3 normal;
  vec3 toEye;
  float eyeCosine;
  float alpha;
  vec3 f0;            // of facets with all of their reflection
  float facets;       // how much of it they have
  float specular;     // the same of those over the base
  float baseBounced;  // `bouncedColor` of the facets over the base
  vec3 lobe;          // the shares of a uniform sky that come back: from one facet, from several, from the base; 1 together for white
  vec3 bounces;
  vec3 base;
  vec3 bouncesOfLight; // the last two for a single light, but for what depends on its angle; 1/pi is in them
  vec3 baseOfLight;
  float diffuseRoughness;
  uint thin;          // 0 of what is not; else the roots of the tint and the share, a byte each
  vec3 evenNormal;    // see `normalInLight`; 0 for none
};

float ggx(float alpha, vec3 normal, vec3 halfway) {
  vec3 across = cross(normal, halfway);
  float sine2 = dot(across, across);   // 1 - cosine^2 would lose the peak
  float spread = sine2 + alpha * alpha * (1.0 - sine2);
  return alpha * alpha / (brdfPi * spread * spread);
}

// over 4 * eyeCosine * lightCosine already
float ggxVisibility(float alpha, float eyeCosine, float lightCosine) {
  vec2 cosines = vec2(eyeCosine, lightCosine);
  vec2 slopes = sqrt(cosines * cosines * (1.0 - alpha * alpha) + alpha * alpha);
  return 0.5 / (lightCosine * slopes.x + eyeCosine * slopes.y);
}

float grazing(float cosine) {
  float x = 1.0 - clamp(cosine, 0.0, 1.0);
  return x * x * x * x * x;
}

vec3 schlick(vec3 f0, float cosine) {
  return f0 + (1.0 - f0) * grazing(cosine);
}

// Of a uniform sky and the cosine to the eye. x: what facets that reflect all do not send back at once; y: what comes back from
// facets that reflect `grazing` alone. Fitted to the integrals: 0.005 more light than there is at most, 0.021 less.
vec2 facetShares(float cosine, float alpha) {
  float c = cosine;
  float a = alpha;
  float lost = c * a * (0.09751 - 0.03174 * a - 0.007918 * c - 0.4718 * c * a + 3.185 * a * a) /
    (1.027 * c * c - 1.168 * c * a + a * a - 1.982 * c * c * a + 5.21 * c * a * a);
  float ofGrazing = grazing(c) * (0.2835 * c * c - 0.145 * c * a + 0.9641 * a * a + 3.26 * c * a * a - 0.3611 * a * a * a) /
    (0.2731 * c * c - 0.05153 * c * a + a * a + 1.237 * c * a * a + 13.46 * a * a * a);
  return vec2(lost, ofGrazing);
}

// the same over all cosines
vec2 meanFacetShares(float alpha) {
  float a = alpha;
  return vec2(a * (0.187 - 0.2817 * a + 2.809 * a * a) / (1.0 - 2.837 * a + 6.526 * a * a),
              (0.05005 + 0.2199 * a) / (1.0 + 6.35 * a + 51.77 * a * a));
}

vec3 lobeShare(vec3 f0, vec2 shares) {
  return f0 * (1.0 - shares.x) + (1.0 - f0) * shares.y;
}

// what is left of white light that has met several facets
vec3 bouncedColor(vec3 f0, vec2 means) {
  vec3 mean = f0 + (1.0 - f0) / 21.0;
  return mean * mean * (1.0 - means.x) / (1.0 - mean * means.x);
}

// The share of light that goes through the facets of a dielectric. Written so that a `specular` of 1 leaves the bits as they are without it.
float throughFacets(vec2 shares, float bounced, float specular) {
  float through = 1.0 - lobeShare(vec3(dielectricF0), shares).x - bounced * shares.x;
  return specular == 1.0 ? through : 1.0 - specular + specular * through;
}

// color: of the base for a dielectric, of the reflection for a metal; specular: how much of its reflection a dielectric has, 0 to 1, the base gets the rest;
// normal, toEye: unit
Reflector reflectorOf(vec3 color, float metallic, float specular, float roughness, vec3 normal, vec3 toEye) {
  Reflector r;
  r.normal = normal;
  // the normal between two vertices may look away from the eye
  r.toEye = normalize(toEye + normal * max(leastCosine - dot(normal, toEye), 0.0));
  r.eyeCosine = clamp(dot(normal, r.toEye), leastCosine, 1.0);
  r.alpha = max(roughness, leastRoughness) * max(roughness, leastRoughness);
  r.facets = 1.0 - (1.0 - metallic) * (1.0 - specular);
  r.f0 = mix(vec3(dielectricF0 * specular), color, metallic) / (r.facets > 0.0 ? r.facets : 1.0);
  r.specular = specular;

  vec2 shares = facetShares(r.eyeCosine, r.alpha);
  vec2 means = meanFacetShares(r.alpha);
  r.baseBounced = bouncedColor(vec3(dielectricF0), means).x;
  r.lobe = r.facets * lobeShare(r.f0, shares);
  r.bounces = mix(vec3(specular * r.baseBounced), bouncedColor(color, means), metallic) * shares.x;
  r.base = color * ((1.0 - metallic) * throughFacets(shares, r.baseBounced, specular));
  r.bouncesOfLight = r.bounces / (brdfPi * means.x);
  r.baseOfLight = r.base / (brdfPi * throughFacets(means, r.baseBounced, specular));
  r.diffuseRoughness = 0.0;
  r.thin = 0u;
  r.evenNormal = vec3(0.0);
  return r;
}

// A leaf, a blade of grass, cloth: of the light that comes under the facets this share leaves on the other side, in the colour of the base times `tint`, the rest comes back.
Reflector withLightThrough(Reflector r, float share, vec3 tint) {
  if (share <= 0.0) return r;

  r.thin = packUnorm4x8(vec4(sqrt(tint), clamp(share, 1.0 / 255.0, 254.0 / 255.0)));
  float back = 1.0 - unpackUnorm4x8(r.thin).a;
  r.base *= back;
  r.baseOfLight *= back;
  return r;
}

bool letsThrough(Reflector r) { return r.thin != 0u; }

// The normal of a triangle for the question what of a light gets to it. A thing that is not thin has one lit side, a thin one is asked from where the light is: only its normal says
// which of its sides that is.
vec3 litSide(Reflector r, vec3 triangle, vec3 toLight) {
  return letsThrough(r) && dot(triangle, toLight) < 0.0 ? -triangle : triangle;
}

// The normal that one light sees. Relief in a normal has no crests that shade each other or light the backs of others: a light that comes in lower than it leans leaves half of it black
// and makes the rest too bright. So it leans the less the lower the light stands over the surface without it.
const float lowLight = 0.7;   // the sine from which on `normal` is believed whole; relief that leans by up to 37 degrees is black nowhere

vec3 normalInLight(Reflector r, vec3 toLight) {
  if (r.evenNormal == vec3(0.0)) return r.normal;
  return normalize(mix(r.evenNormal, r.normal, clamp(dot(r.evenNormal, toLight) / lowLight, 0.0, 1.0)));
}

// EON, Portsmouth, Kutz, Hill 2025: Oren-Nayar, and what the grains lose at once comes back. Here it comes back in the colour of the base, not deeper: so a
// uniform sky sees no grains, and all that a light needs is one number more.
const float grainsLost = 0.5 - 2.0 / (3.0 * brdfPi);
const float grainsLostInMean = grainsLost - (2.0 / 3.0 - 28.0 / (15.0 * brdfPi));

// from 0 to `grainsLost`; fitted to the integral, 0.0007 off at most
float lostInGrains(float cosine) {
  return cosine * (0.3100602 + cosine * (0.17261008 - 0.19423555 * cosine));
}

// The base is of grains that hide and light each other, as those of dry asphalt, concrete or soil: brighter towards where the light comes from, darker away from it.
// diffuseRoughness: from 0, Lambert, to 1
Reflector withRoughBase(Reflector r, float diffuseRoughness) {
  r.baseOfLight /= 1.0 + grainsLost * diffuseRoughness;
  r.diffuseRoughness = diffuseRoughness;
  return r;
}

// `baseOfLight` for a light on the other side of a thin thing: without grains
vec3 baseThrough(Reflector r) {
  vec4 thin = unpackUnorm4x8(r.thin);
  return thin.rgb * thin.rgb * r.baseOfLight * (thin.a / (1.0 - thin.a) * (1.0 + grainsLost * r.diffuseRoughness));
}

// cd/m2 for a lux on a surface that faces the light; toLight is unit
vec3 reflectedLight(Reflector r, vec3 toLight) {
  float cosine = dot(r.normal, toLight);
  if (cosine <= 0.0 && letsThrough(r)) return -cosine * throughFacets(facetShares(max(-cosine, leastCosine), r.alpha), r.baseBounced, r.specular) * baseThrough(r);
  if (cosine <= 0.0) return vec3(0.0);

  vec3 halfway = normalize(r.toEye + toLight);
  vec3 lobe = schlick(r.f0, dot(r.toEye, halfway)) * (ggx(r.alpha, r.normal, halfway) * ggxVisibility(r.alpha, r.eyeCosine, cosine) * r.facets);
  vec2 shares = facetShares(max(cosine, leastCosine), r.alpha);
  float base = throughFacets(shares, r.baseBounced, r.specular);
  float side = dot(r.toEye, toLight) - r.eyeCosine * cosine;
  if (side > 0.0) side /= max(r.eyeCosine, cosine);
  base *= 1.0 + r.diffuseRoughness * (side + lostInGrains(r.eyeCosine) / grainsLostInMean * lostInGrains(cosine));
  return cosine * (lobe + r.bouncesOfLight * shares.x + r.baseOfLight * base);
}

// cd/m2; mirrored: what the sky shows at reflect(-toEye, normal) to a mirror of this roughness; illuminance: lux of the sky
vec3 reflectedSky(Reflector r, vec3 mirrored, vec3 illuminance) {
  return r.lobe * mirrored + (r.bounces + r.base) * illuminance / brdfPi;
}

// the same of the sky behind; illuminance: lux on the other side
vec3 skyThrough(Reflector r, vec3 illuminance) {
  return throughFacets(meanFacetShares(r.alpha), r.baseBounced, r.specular) * baseThrough(r) * illuminance;
}

// The normal turns inside a pixel, and what turns too fast for it is roughness: Tokuyoshi and Kaplanyan 2021, listing 5.
// Never 0, which asks an environment for what the eye sees, with the sun in it. turnX, turnY: dFdx and dFdy of the interpolated normal
float widenedRoughness(float roughness, vec3 turnX, vec3 turnY) {
  float alpha = roughness * roughness;
  float turned = min((dot(turnX, turnX) + dot(turnY, turnY)) / brdfPi, 0.18);
  return max(sqrt(sqrt(min(alpha * alpha + turned, 1.0))), leastRoughness);
}
