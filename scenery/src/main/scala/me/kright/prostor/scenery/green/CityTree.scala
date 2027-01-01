package me.kright.prostor.scenery.green

import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.{PlantHabit, PlantKind, Plants}

import scala.collection.immutable.ArraySeq

/** Trees and bushes of a town, by the plants of `prostor-nature`: here are only those that people plant.
 *
 * @param shapes how many that differ */
enum CityTree(planted: PlantKind, val shapes: Int = 1) derives CanEqual {
  case Linden extends CityTree(PlantKind.oak.copy(name = "linden", height = 13, crownFrom = 0.2, crownRadius = 4.2, trunkRadius = 0.2, boughs = 34, twig = 1.0, leafColor = LinearColor(0.055, 0.098, 0.028)), shapes = 2)
  case Maple extends CityTree(PlantKind.oak.copy(name = "maple", height = 14, crownFrom = 0.22, crownRadius = 5.4, trunkRadius = 0.24, boughs = 30, twig = 1.15, leaf = 0.14, leafWidth = 0.8, leafColor = LinearColor(0.070, 0.112, 0.030)), shapes = 2)
  case Chestnut extends CityTree(PlantKind.oak.copy(name = "chestnut", height = 14.5, crownFrom = 0.17, crownRadius = 5.0, trunkRadius = 0.27, boughs = 38, twig = 1.2, leaf = 0.17, leafWidth = 0.45, leafColor = LinearColor(0.040, 0.078, 0.022)))
  case Plane extends CityTree(PlantKind.oak.copy(name = "plane", height = 18, crownFrom = 0.28, crownRadius = 6.6, trunkRadius = 0.32, boughs = 30, twig = 1.3, leaf = 0.16, leafWidth = 0.85, leafColor = LinearColor(0.078, 0.115, 0.042), barkColor = LinearColor(0.26, 0.25, 0.19)))
  case Oak extends CityTree(PlantKind.oak)
  case Birch extends CityTree(PlantKind.birch)
  /** the light one of streets in new towns */
  case Locust extends CityTree(PlantKind.birch.copy(name = "locust", height = 11, crownFrom = 0.28, crownRadius = 4.0, trunkRadius = 0.15, boughs = 30, droop = 0.1, leaf = 0.06, leafWidth = 0.45, leafColor = LinearColor(0.105, 0.145, 0.034), barkColor = LinearColor(0.10, 0.085, 0.07), isWhite = false))
  case Poplar extends CityTree(PlantKind.oak.copy(name = "poplar", height = 21, crownFrom = 0.08, crownRadius = 2.0, trunkRadius = 0.25, boughs = 46, twig = 1.0, leaf = 0.07, leafWidth = 0.9, leafColor = LinearColor(0.052, 0.088, 0.030)))
  case Willow extends CityTree(PlantKind.birch.copy(name = "willow", height = 11, crownFrom = 0.2, crownRadius = 5.2, trunkRadius = 0.3, boughs = 44, droop = 1, twig = 1.5, leaf = 0.09, leafWidth = 0.2, leafColor = LinearColor(0.092, 0.128, 0.046), barkColor = LinearColor(0.12, 0.10, 0.08), isWhite = false))
  /** apple, cherry, plum */
  case Fruit extends CityTree(PlantKind.oak.copy(name = "fruit", height = 5.2, crownFrom = 0.26, crownRadius = 2.5, trunkRadius = 0.1, boughs = 22, twig = 0.7, leaf = 0.08, leafWidth = 0.5, leafColor = LinearColor(0.060, 0.100, 0.034)), shapes = 2)
  /** with dark red leaves */
  case Copper extends CityTree(PlantKind.oak.copy(name = "copper beech", height = 13, crownFrom = 0.14, crownRadius = 4.8, trunkRadius = 0.25, boughs = 36, leafColor = LinearColor(0.052, 0.024, 0.024)))
  case Spruce extends CityTree(PlantKind.spruce)
  case Pine extends CityTree(PlantKind.pine)
  case Thuja extends CityTree(PlantKind.spruce.copy(name = "thuja", height = 5, crownFrom = 0.01, crownRadius = 0.85, trunkRadius = 0.07, boughs = 150, droop = -0.4, twig = 0.5, leafColor = LinearColor(0.040, 0.072, 0.028)))
  case Bush extends CityTree(PlantKind.bush, shapes = 2)
  case Lilac extends CityTree(PlantKind.bush.copy(name = "lilac", height = 3.0, crownRadius = 1.6, boughs = 22, leaf = 0.09, leafWidth = 0.7, leafColor = LinearColor(0.050, 0.094, 0.036)))
  case Olive extends CityTree(PlantKind.oak.copy(name = "olive", height = 5.5, crownFrom = 0.22, crownRadius = 2.7, trunkRadius = 0.2, boughs = 26, twig = 0.7, leaf = 0.06, leafWidth = 0.28, leafColor = LinearColor(0.062, 0.075, 0.042)), shapes = 2)
  case Cypress extends CityTree(PlantKind.spruce.copy(name = "cypress", height = 9, crownFrom = 0.01, crownRadius = 1.05, trunkRadius = 0.1, boughs = 300, droop = -0.4, twig = 0.55, leafColor = LinearColor(0.030, 0.052, 0.024)))
  /** of dry hills: juniper, mastic, thorns */
  case Thorn extends CityTree(PlantKind.bush.copy(name = "thorn", height = 1.4, crownRadius = 1.1, leaf = 0.05, leafWidth = 0.4, leafColor = LinearColor(0.060, 0.064, 0.036)), shapes = 2)

  /** in the sun of an open place its leaves are lighter than in a wood */
  val kind: PlantKind = planted.copy(leafColor = LinearColor(planted.leafColor.r * 1.9, planted.leafColor.g * 1.8, planted.leafColor.b * 1.6))
  val sources: ArraySeq[ModelSource] = ArraySeq.tabulate(shapes)(shape => Plants.source(kind, shape + 1))

  def isBush: Boolean = kind.isLow

  def hasNeedles: Boolean = kind.habit == PlantHabit.Spruce || kind.habit == PlantHabit.Pine
}
