// gives: float skyUnderCrowns(GroundViewAt ground, vec2 p, float height)
// takes: nature_ground

// 0 to 1, how much of the sky is left to what stands in a wood: little at the foot of trunks, all of it over the crowns.
// p: x and z in the world; height: over the sea
float skyUnderCrowns(GroundViewAt ground, vec2 p, float height) {
  float cover = smoothstep(0.15, 0.85, coverAt(ground, p));
  if (cover <= 0.0) return 1.0;
  float over = height - heightOfCell(ground, p, groundLevel(ground, groundDistance(ground, p)));
  return mix(1.0, mix(0.25, 1.0, smoothstep(1.0, 11.0, over)), cover);
}
