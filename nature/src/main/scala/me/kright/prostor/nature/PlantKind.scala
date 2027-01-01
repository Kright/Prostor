package me.kright.prostor.nature

import me.kright.prostor.model.LinearColor

/** A plant by numbers; `PlantKind.oak.copy(…)` makes another. Metres are of a grown one, a wood has it by 0.7 to 1.3 of that.
 *
 * @param crownFrom   where the crown begins, a share of the height
 * @param trunkRadius near the ground
 * @param boughs      that leave the trunk
 * @param droop       how far they hang: 1 for a spruce, 0 for an oak
 * @param twig        length of a twig with its leaves
 * @param leaf        length of a leaf or a needle
 * @param leafWidth   by its length
 * @param isWhite     bark of a birch, white with dark lips, else fibres
 * @param shade       how much of the light that falls on its crown does not come to the ground, 0 to 1: under a light one there is turf among the litter. For woods of other kinds at other places, see [[WoodsLook]] */
final case class PlantKind(name: String, habit: PlantHabit, height: Double, crownFrom: Double, crownRadius: Double, trunkRadius: Double, boughs: Int, droop: Double, twig: Double,
                           leaf: Double, leafWidth: Double, leafColor: LinearColor, barkColor: LinearColor, isWhite: Boolean = false, shade: Double = 1) derives CanEqual {
  /** below it one steps over: such plants stand closer, at the edges of a wood */
  def isLow: Boolean = height < 4

  def hasNeedles: Boolean = habit == PlantHabit.Spruce || habit == PlantHabit.Pine

  require(height > 0 && crownRadius > 0 && trunkRadius > 0 && twig > 0 && leaf > 0 && leafWidth > 0, s"the $name: its measures are above 0")
  require(crownFrom >= 0 && crownFrom < 0.95, s"the crown of the $name begins at $crownFrom of its height, 0 to 0.95")
  require(shade >= 0 && shade <= 1, s"the crown of the $name keeps $shade of the light from the ground, 0 to 1")
  require(trunkRadius * 1.3 <= WoodsPlan.widest, s"the trunk of the $name is $trunkRadius m thick")
  require(boughs >= 3 && boughs <= 400, s"the $name has $boughs boughs, 3 to 400")
}


object PlantKind {
  val oak: PlantKind = PlantKind("oak", PlantHabit.Broadleaf, height = 13, crownFrom = 0.24, crownRadius = 5.2, trunkRadius = 0.24, boughs = 26, droop = 0, twig = 1.1, leaf = 0.10, leafWidth = 0.62,
    leafColor = LinearColor(0.052, 0.088, 0.027), barkColor = LinearColor(0.115, 0.092, 0.068))
  val birch: PlantKind = PlantKind("birch", PlantHabit.Broadleaf, height = 15, crownFrom = 0.27, crownRadius = 3.1, trunkRadius = 0.15, boughs = 36, droop = 0.5, twig = 1.0, leaf = 0.07, leafWidth = 0.76,
    leafColor = LinearColor(0.072, 0.112, 0.036), barkColor = LinearColor(0.42, 0.40, 0.36), isWhite = true, shade = 0.7)
  val spruce: PlantKind = PlantKind("spruce", PlantHabit.Spruce, height = 18, crownFrom = 0.05, crownRadius = 3.7, trunkRadius = 0.21, boughs = 210, droop = 1, twig = 1.3, leaf = 0.05, leafWidth = 0.1,
    leafColor = LinearColor(0.034, 0.066, 0.026), barkColor = LinearColor(0.110, 0.078, 0.056))
  val pine: PlantKind = PlantKind("pine", PlantHabit.Pine, height = 19, crownFrom = 0.52, crownRadius = 3.6, trunkRadius = 0.20, boughs = 40, droop = -0.1, twig = 0.8, leaf = 0.12, leafWidth = 0.05,
    leafColor = LinearColor(0.050, 0.080, 0.038), barkColor = LinearColor(0.175, 0.104, 0.066), shade = 0.65)
  val dead: PlantKind = PlantKind("dead", PlantHabit.Bare, height = 11, crownFrom = 0.28, crownRadius = 2.4, trunkRadius = 0.17, boughs = 18, droop = 0.1, twig = 1.5, leaf = 0.1, leafWidth = 0.5,
    leafColor = LinearColor(0.12, 0.105, 0.085), barkColor = LinearColor(0.150, 0.130, 0.108), shade = 0.2)
  val bush: PlantKind = PlantKind("bush", PlantHabit.Bush, height = 2.0, crownFrom = 0, crownRadius = 1.3, trunkRadius = 0.03, boughs = 18, droop = 0.1, twig = 0.65, leaf = 0.07, leafWidth = 0.6,
    leafColor = LinearColor(0.058, 0.096, 0.031), barkColor = LinearColor(0.100, 0.082, 0.062))
}
