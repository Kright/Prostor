package me.kright.prostor.loading

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.scene.{Scene, SceneNode}

import java.util.concurrent.atomic.AtomicInteger
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** A world by numbers whose makers are as slow, as broken and as empty as is asked for, and a look at the scene that knows nothing of how it came there: each thing in it tells of its square by its material.
 *
 * @param slowMs at the most, for each square */
final class CellTrial(slowMs: Int = 0, isSea: WorldCell => Boolean = _ => false, fails: (WorldCell, CellForm) => Boolean = (_, _) => false, height: WorldCell => Double = _ => 0, boxes: Int = 1) {
  val asked = new AtomicInteger

  def isDivided(cell: WorldCell): Boolean = !isSea(cell)

  def box(cell: WorldCell): Pga3dAABB = Pga3dAABB(Pga3dPoint(cell.west, height(cell), cell.north), Pga3dPoint(cell.east, height(cell) + 50, cell.south))

  def things(cell: WorldCell, form: CellForm): ArraySeq[PartThing] = {
    asked.incrementAndGet()
    val chance = new Random(cell.hashCode * 31L + form.hashCode)
    if (slowMs > 0) Thread.sleep(chance.nextInt(slowMs + 1))
    if (fails(cell, form)) throw new IllegalStateException(s"no rocks at ${cell.ix} ${cell.iz}")
    if (isSea(cell)) ArraySeq.empty
    else ArraySeq(PartModel(Placement.at(cell.middleX, 0, cell.middleZ)) {
      if (slowMs > 0) Thread.sleep(chance.nextInt(slowMs + 1))
      val half = cell.side / 2
      Model(Node("rocks", parts = ArraySeq.tabulate(boxes)(i => MeshPart(SolidMesh.box("rock", -half, i, -half, half, i + 1, half), Material(CellTrial.nameOf(cell, form))))))
    })
  }
}


object CellTrial {
  def nameOf(cell: WorldCell, form: CellForm): String = s"${cell.side.toInt} ${cell.ix} ${cell.iz} ${form.name}"

  /** squares that the scene draws */
  def seenIn(scene: Scene): ArraySeq[(cell: WorldCell, name: String)] = {
    def names(node: SceneNode): Iterator[String] = if (!node.isSeen) Iterator.empty else node.parts.iterator.map(_.material.value.name).distinct ++ node.children.iterator.flatMap(names)

    for (name <- scene.roots.flatMap(names)) yield {
      val words = name.split(" ", 4)
      (cell = WorldCell(words(1).toInt, words(2).toInt, words(0).toDouble), name = words(3))
    }
  }

  /** square metres of the world that are covered; an error if some are twice */
  def areaOf(seen: ArraySeq[WorldCell], cells: CellRange): Double = {
    val all = seen.toSet
    require(all.size == seen.size, s"two at one place: ${seen.diff(seen.distinct).take(3)}")
    val sides = seen.map(_.side).distinct.sorted
    for (cell <- seen; side <- sides if side > cell.side) require(!all.contains(WorldCell.at(cell.middleX, cell.middleZ, side)), s"$cell lies in another one of $side m")
    seen.map { cell =>
      Math.max(0, Math.min(cell.east, cells.east) - Math.max(cell.west, cells.west)) * Math.max(0, Math.min(cell.south, cells.south) - Math.max(cell.north, cells.north))
    }.sum
  }

  /** Flights of some hundred metres a second between jumps to anywhere, from the ground to 20 km up. */
  def way(cells: CellRange, frames: Int, random: Random): Iterator[(at: Pga3dPoint, speed: Pga3dVector)] = {
    def within(from: Double, to: Double): Double = random.between(from, to)

    Iterator.continually(()).flatMap { _ =>
      val start = Pga3dPoint(within(cells.west, cells.east), if (random.nextBoolean()) within(2, 300) else within(300, 20_000), within(cells.north, cells.south))
      val speed = Pga3dVector(within(-600, 600), 0, within(-600, 600))
      Iterator.tabulate(random.between(5, 120))(i => (at = start + speed * (i / 60.0), speed = speed))
    }.take(frames)
  }
}
