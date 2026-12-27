// gives: float sunLit(ShadowSampling sampling, ShadowPlace place)
// takes: shadow_filter, shadow_tap
// the share of the light of the sun that gets to a place of one of its maps
float sunLit(ShadowSampling sampling, ShadowPlace place) { return litShare(sampling, place); }
