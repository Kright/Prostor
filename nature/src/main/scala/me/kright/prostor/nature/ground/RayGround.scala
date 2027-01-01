package me.kright.prostor.nature.ground

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoopWork
import me.kright.prostor.model.{LinearColor, Material, Mesh, Placement}
import me.kright.prostor.nature.{GroundPaint, GroundWindows, Land}
import me.kright.prostor.raytracing.RayStandIn
import me.kright.prostor.scene.{LiveMesh, ViewKind}
import me.kright.prostor.vulkan.VulkanCommandList

import java.lang.foreign.{Arena, MemorySegment}
import java.util.concurrent.{CompletableFuture, Executor}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What rays meet in place of the [[me.kright.prostor.nature.Ground]]: coarse meshes around the eye, one over the other, the finest on top. Counted and recorded by the executor, coloured by the card,
 * written by the loop. */
private[nature] final class RayGround(app: ProstorApp, land: Land, windows: GroundWindows) extends AutoCloseable {
  import RayGround.*
  import app.given

  private val grids = Array.tabulate(RayGrid.count)(new RayGrid(land, _))
  private val meshes = new Array[LiveMesh | Null](RayGrid.count)
  /** where each is to go, or stands */
  private val columns, rows = new Array[Int](RayGrid.count)
  private val moving = new Array[Boolean](RayGrid.count)
  /** what each was coloured with */
  private val painted = new Array[GroundPaint | Null](RayGrid.count)
  private val executor: Executor = if (app.isAtOnce) _.run() else app.executor
  private var counting: CompletableFuture[VulkanCommandList] | Null = null
  private var countedFor: GroundPaint | Null = null
  private var isColoring = false
  private val colors: LoopWork[RayColors] = app.work("the ground for rays") { _ =>
    app.scene.prepare(ArraySeq(material))
    new RayColors(app.glsl)
  }

  /** Once a frame, after the windows.
   *
   * @param paint of the drawn ground, another object when its look is another one */
  def follow(x: Double, z: Double, paint: GroundPaint): Unit = {
    val made = colors.result
    if (made != null) {
      if (counting == null && !isColoring && plan(x, z, paint)) {
        countedFor = paint
        counting = CompletableFuture.supplyAsync(() => count(made, paint), executor)
      }
      val counted = counting
      if (counted != null && counted.isDone) {
        counting = null
        color(counted.join().nn, paint)
      }
      if (isColoring) {
        val read = if (app.isAtOnce) made.await() else made.ready
        if (read != null) {
          // one a frame, the finest first: all at once were 5 ms of the loop
          showNext(read)
          if (app.isAtOnce) while (moving.contains(true)) showNext(read)
          isColoring = moving.contains(true)
        }
      }
    }
  }

  /** whether all stands that the windows have room for */
  def isReady: Boolean = colors.result != null && counting == null && !isColoring && painted.exists(_ != null)

  /** @return whether one has to move */
  private def plan(x: Double, z: Double, paint: GroundPaint): Boolean = {
    var isAny = false
    var number = 0
    while (number < grids.length) {
      val isAway = Math.abs(x - middle(columns(number), number)) >= step * grids(number).cell || Math.abs(z - middle(rows(number), number)) >= step * grids(number).cell
      if (isAway || painted(number) == null) {
        columns(number) = firstOf(x, number)
        rows(number) = firstOf(z, number)
      }
      moving(number) = (isAway || (painted(number) ne paint)) && isWhole(number)
      // it is asked again when its window is there
      if (isAway && !moving(number)) painted(number) = null
      isAny ||= moving(number)
      number += 1
    }
    isAny
  }

  private def count(made: RayColors, paint: GroundPaint): VulkanCommandList = {
    for (number <- grids.indices if moving(number)) {
      val level = grids(number).level
      grids(number).measure(columns(number), rows(number), (column, row) => windows.heightOf(level, column, row))
    }
    made.record(moving, columns, rows, paint, number => windows.viewOf(number, middle(columns(number), number), middle(rows(number), number)))
  }

  private def color(list: VulkanCommandList, paint: GroundPaint): Unit = {
    // the pictures of another paint may be gone, and a window that has left may have been read while it was written
    val isOfNow = countedFor eq paint
    for (number <- grids.indices if moving(number)) {
      moving(number) = isOfNow && isWhole(number)
      painted(number) = if (moving(number)) paint else null
    }
    isColoring = moving.contains(true)
    if (isColoring) app.device.queue.submit(list) else list.close()
  }

  private def isWhole(number: Int): Boolean = {
    val half = (RayGrid.cells / 2 + 2) * grids(number).cell
    val x = middle(columns(number), number)
    val z = middle(rows(number), number)
    windows.around(grids(number).level, x, z) > half && windows.around(number, x, z) > half
  }

  private def showNext(read: MemorySegment): Unit = {
    val number = moving.indexOf(true)
    moving(number) = false
    val grid = grids(number)
    if (meshes(number) == null) meshes(number) = Using.resource(Arena.ofShared().nn) { arena =>
      val made = app.scene.live(mesh(grid.cell)(using arena), material, Placement.id)
      app.scene.seenIn(made.node, ViewKind.Ray)
      made
    }
    val live = meshes(number).nn
    val (positions, surface, written) = (live.positions, live.surface, live.colors.nn)
    var corner = 0
    while (corner < RayGrid.corners * RayGrid.corners) {
      positions.set(corner, positions.x(corner), grid.heights(corner), positions.z(corner))
      surface.setNormal(corner, grid.fallX(corner), 1, grid.fallZ(corner))
      RayStandIn.write(surface, written, corner, RayColors.color(read, number, corner), up = grid.ups(corner), sky = RayColors.sky(read, number, corner))
      corner += 1
    }
    app.scene.move(live.node, Placement.at(columns(number) * grid.cell, 0, rows(number) * grid.cell))
    app.scene.update(live)
  }

  override def close(): Unit = {
    val counted = counting
    if (counted != null) counted.handle((list, _) => if (list != null) list.close()).nn.join()
    val made = colors.result
    colors.close()
    if (made != null) made.close()
    for (mesh <- meshes if mesh != null) mesh.nn.close()
  }
}


private[nature] object RayGround {
  /** cells by which a grid goes on */
  private inline val step = 4

  val material: Material = RayStandIn.material("ground for rays").copy(diffuseRoughness = GroundPaint.rough, specular = 0.1)

  private def firstOf(eye: Double, number: Int): Int = Math.round(eye / (step << number)).toInt * step - RayGrid.cells / 2

  private def middle(first: Int, number: Int): Double = (first + RayGrid.cells / 2).toDouble * (1 << number)

  private def mesh(cell: Int)(using Arena): Mesh = {
    import RayGrid.{cells, corners}
    val places = FlatArray.from(ArraySeq.tabulate(corners * corners)(i => Pga3dPoint(i % corners * cell, 0, i / corners * cell)))
    val normals = FlatArray.from(ArraySeq.fill(corners * corners)(Pga3dVector(0, 1, 0)))
    val triangles = Array.tabulate(cells * cells) { i =>
      val corner = i / cells * corners + i % cells
      Array(corner, corner + corners, corner + corners + 1, corner, corner + corners + 1, corner + 1)
    }.flatten
    Mesh(s"ground for rays of $cell m", places, triangles, normals = normals).colored((_, _) => LinearColor.black)
  }
}
