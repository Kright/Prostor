package me.kright.prostor.examples.islands

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.{FastRange, MathUtil}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{HeightMap, Placement}
import me.kright.prostor.nature.Noise

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** The heights of the land and of the bottom of the sea, and where on it houses, lanterns and trees stand. */
final class Archipelago {
  private val wild: HeightMap = HeightMap.around(Archipelago.half, cell = 10)(Archipelago.height)
  val hills: HeightMap = Archipelago.runway.levelled(wild)

  /** of the land or the water */
  def surface(x: Double, z: Double): Double = Math.max(hills.height(x, z), 0)

  /** Metres along a ray that goes down to the land, `reach` at the most. A few steps, each as far as the land is under the last one.
   *
   * @param way a unit vector */
  def distance(from: Pga3dPoint, way: Pga3dVector, reach: Double): Double = {
    if (way.y > -0.3) return reach
    var far = 0.0
    for (_ <- FastRange(4)) {
      val place = from + way * far
      far = Math.clamp(far + (place.y - hills.height(place.x, place.z)) / -way.y, 0.0, reach)
    }
    far
  }

  /** two rows along the street of each village, their doors, on +z, towards it */
  val houses: ArraySeq[Placement] = {
    val random = new Random(11)
    for (village <- Archipelago.villages; row <- ArraySeq(-1, 1); i <- -4 to 4;
         place <- village.at(19.0 * i + random.between(-2.0, 2.0), row * random.between(11.0, 15.0), yaw = -row * Math.PI / 2 + random.between(-0.1, 0.1), this)) yield place
  }

  val lanterns: ArraySeq[Placement] =
    for (village <- Archipelago.villages; i <- -4 to 4; place <- village.at(22.0 * i, if (i % 2 == 0) 5.5 else -5.5, yaw = 0, this)) yield place

  /** Woods, by kinds: firs are the first `firs` of them and grow higher up. They are sown on the wild land and felled where the runway lies. */
  def trees(kinds: Int, firs: Int): ArraySeq[FlatArray[Placement]] = {
    val random = new Random(5)
    val places = Array.fill(kinds)(ArraySeq.newBuilder[Placement])
    for (_ <- 0 until 80_000) {
      val (x, z) = (random.between(-3000.0, 3000.0), random.between(-3000.0, 3000.0))
      val height = wild.height(x, z)
      val isWood = Noise.octaves(x / 260, z / 260, 3) + 0.25 * random.nextDouble() > 0.06
      if (isWood && height > 5.5 && height < 190 && wild.normal(x, z).y > 0.8 && Archipelago.villages.forall(it => Math.hypot(it.x - x, it.z - z) > 105)) {
        val kind = if (height + 50 * random.nextGaussian() > 70) random.nextInt(firs) else random.between(firs, kinds)
        val tree = Placement.at(x, hills.height(x, z) - 0.2, z, yaw = random.nextDouble() * 2 * Math.PI, scale = random.between(0.75, 1.45))
        if (Archipelago.runway.distance(x, z) > 25 && hills.height(x, z) > 4) places(kind) += tree
      }
    }
    places.map(it => FlatArray.from(it.result())).to(ArraySeq)
  }
}


object Archipelago {
  val half = 3200.0

  private val islands = Seq((0, 0, 980, 300), (1650, -500, 760, 150), (1350, 1250, 640, 105), (-250, 1750, 820, 190), (-1650, 950, 620, 110), (-1850, -650, 760, 220),
    (-650, -1800, 760, 140), (850, -1750, 420, 60), (2350, 500, 260, 45), (-1000, 2650, 260, 40), (-2700, 300, 300, 70), (300, -2700, 330, 60))

  val villages: ArraySeq[Village] = ArraySeq(Village(1150, -330, 0.3), Village(1000, 1000, -0.7), Village(-560, 1250, 1.2), Village(-1350, 700, 0.8), Village(-1330, -400, -0.35),
    Village(-420, -1300, 1.5), Village(620, 480, -0.8))

  /** On the south of an island, the sea at both its ends. One comes to it from the east, over open water. */
  val runway: Runway = Runway(Pga3dPoint(1605, 6.5, -1040), yaw = Math.toRadians(80), length = 850, width = 36)

  /** round islands, bent by noise, with crests on them, and a level place for each village */
  private def height(x: Double, z: Double): Double = {
    val bentX = x + 170 * Noise.octaves(x / 520, z / 520, 3)
    val bentZ = z + 170 * Noise.octaves(x / 520 + 40, z / 520 - 60, 3)
    val shares = islands.map((toX, toZ, radius, _) => 1 - Math.hypot(bentX - toX, bentZ - toZ) / radius)
    val inside = shares.max
    val wild = if (inside <= 0) Math.max(-45, 110 * inside) else {
      val land = islands.zip(shares).map((island, share) => island(3) * MathUtil.smoothStep(share)).sum
      val high = land * (0.42 + 0.95 * Noise.ridges(x / 430, z / 430, 5))
      high + 14 * Noise.octaves(x / 130, z / 130, 4) * Math.min(1, high / 25) + 26 * inside
    }
    villages.foldLeft(wild) { (height, village) =>
      val far = Math.hypot(x - village.x, z - village.z) + 25 * Noise.value(x / 60, z / 60)
      Noise.mix(5.5, height, MathUtil.smoothStep(90, 260, far))
    }
  }
}
