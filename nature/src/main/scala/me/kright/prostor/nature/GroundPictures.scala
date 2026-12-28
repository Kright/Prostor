package me.kright.prostor.nature

import me.kright.prostor.model.Texture

/** What the ground is made of near the eye, seen from above; each repeats without a seam. In red and green x and y of a normal, 0.5 for 0, x to the right and y down the picture; in blue
 * the height, by which kinds reach into each other; in alpha how light it is, 0.5 on average.
 *
 * @param turf  2 m of it, and larger again
 * @param soil  of roads and under trees, 2.6 m
 * @param rock  5 m, and twice larger
 * @param sand  3.7 m
 * @param noise wide spots in red, smaller ones in green, grains in blue */
final case class GroundPictures(turf: Texture, soil: Texture, rock: Texture, sand: Texture, noise: Texture)
