package me.kright.prostor.scenery.green

/** Which trees stand where, a kind as many times as it is likely.
 *
 * @param ofWaste   where nobody plants and nobody mows
 * @param ofNeedles two of which a map tells no more than their leaves, and so of `ofBushes` */
final class TreeKinds(val ofStreets: Array[CityTree], val ofParks: Array[CityTree], val ofGardens: Array[CityTree], val ofCourts: Array[CityTree], val ofWoods: Array[CityTree], val ofGraves: Array[CityTree],
                      val ofWaste: Array[CityTree], val ofNeedles: Array[CityTree], val ofBushes: Array[CityTree])


object TreeKinds {
  import CityTree.*

  /** of the middle of Europe */
  val usual: TreeKinds = new TreeKinds(
    ofStreets = Array(Linden, Linden, Maple, Plane, Locust, Chestnut, Linden, Maple),
    ofParks = Array(Linden, Maple, Oak, Chestnut, Plane, Birch, Linden, Maple, Oak, Linden, Pine, Spruce, Locust, Willow, Maple, Plane, Oak, Chestnut, Birch, Locust),
    ofGardens = Array(Fruit, Fruit, Fruit, Maple, Birch, Linden, Thuja, Spruce, Fruit, Oak, Fruit, Locust, Fruit, Maple, Birch, Linden, Fruit, Thuja, Fruit, Locust, Oak),
    ofCourts = Array(Linden, Maple, Fruit, Locust, Birch, Chestnut, Fruit),
    ofWoods = Array(Oak, Linden, Birch, Maple, Oak, Pine, Spruce),
    ofGraves = Array(Thuja, Thuja, Birch, Linden, Spruce, Maple, Thuja),
    ofWaste = Array(Birch, Birch, Birch, Willow, Birch, Locust),
    ofNeedles = Array(Spruce, Pine),
    ofBushes = Array(Bush, Lilac))

  /** of a [[me.kright.prostor.region.surface.DrySummer]] */
  val ofDryLand: TreeKinds = new TreeKinds(
    ofStreets = Array(Plane, Olive, Locust, Cypress, Plane, Pine, Locust, Olive),
    ofParks = Array(Pine, Olive, Cypress, Plane, Pine, Locust, Olive, Poplar, Pine, Cypress),
    ofGardens = Array(Fruit, Olive, Fruit, Cypress, Olive, Locust, Fruit, Pine, Fruit, Olive, Cypress),
    ofCourts = Array(Olive, Olive, Fruit, Pine, Olive, Locust, Cypress),
    ofWoods = Array(Pine, Pine, Pine, Pine, Cypress, Pine, Oak, Pine),
    ofGraves = Array(Cypress, Cypress, Olive, Cypress, Pine),
    ofWaste = Array(Olive, Locust, Olive),
    ofNeedles = Array(Pine, Cypress),
    ofBushes = Array(Thorn, Bush))
}
