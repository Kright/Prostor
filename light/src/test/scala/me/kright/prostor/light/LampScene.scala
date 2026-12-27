package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{HdrPicture, Viewpoint}
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.scene.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** A scene and the maps of its lamps, frame after frame, without a picture.
 *
 * @param suns with maps, null for a night without a moon */
final class LampScene(compiler: ShaderCompiler, settings: LampShadows, lods: LodRule[?] = new OneVersion(0), suns: TestSuns | Null = null,
                      precise: PreciseShadows = PreciseShadows(), candela: LampCandela | Null = null)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val scene: Scene = scope(new Scene(compiler, if (suns == null) TestNight.clear else suns, HdrPicture.formats(), lods, lighting = LampLighting))
  scene.prepare(ShadowImage.formats)
  val placer: MapRowPlacer = scope(new MapRowPlacer(compiler))
  private val culler = scope(new ShadowCuller(compiler))
  val boxes: PreciseBoxes = scope(new PreciseBoxes(precise))
  private val sun = if (suns == null) null else scope(new SunMaps(scene, SunShadows(side = 512, levels = 3), boxes))
  val maps: LampMaps = scope(new LampMaps(scene, placer, settings, boxes, candela))
  val light = new FrameLamps
  private val probe = scope(new ShadowProbe(compiler, "lampShare", LightGlsl.lampShadow))
  private val dummy = LampRow.of(Lamp(Beam.point(1)), BeamPictures.none, Placement.id, SeenArea.none)

  private var seen: SceneSelection | Null = null

  /** maps, faces of a lamp each, that the last frame has drawn */
  var drawn = 0

  /** @return the shares at `places` */
  def frame(viewpoint: Viewpoint, places: ArraySeq[ProbedPlace] = ArraySeq.empty, maps: LampMaps = maps): ArraySeq[Double] = {
    val rows = new RowsCheck(maps.rows.kept)
    device.queue.run("test/frame") { list =>
      record(list, viewpoint, maps)
      rows.keep(list, 2 * maps.count)
      light.write(list, viewpoint, Math.max(light.still.end, light.moving.end), maps = maps)(_ => dummy)
      probe.ask(list, light.address, viewpoint.origin, places)
    }.await()
    rows.require(maps.write(_, seen.nn))
    culler.tell()
    probe.shares()
  }

  /** begins a frame that is given up after its maps are drawn */
  def giveUp(viewpoint: Viewpoint): Unit = device.queue.record("test/given up")(record(_, viewpoint, maps)).close()

  private def record(list: VulkanCommandList, viewpoint: Viewpoint, maps: LampMaps): Unit = {
    val seen = scene.select(list, viewpoint)
    this.seen = seen
    val draws = culler.begin(list, seen)
    if (sun != null) sun.plan(list, seen, draws)
    maps.plan(list, seen, light, draws)
    drawn = draws.size
    culler.cull(list, draws)
    if (sun != null) sun.draw(list)
    maps.draw(list)
    maps.write(list, seen)
  }

  /** the shares by maps drawn at once */
  def drawnAtOnce(viewpoint: Viewpoint, places: ArraySeq[ProbedPlace]): ArraySeq[Double] = {
    val fresh = new LampMaps(scene, placer, maps.settings.copy(texelsAFrame = Int.MaxValue))
    try {
      for (lamp <- maps.lamps) fresh.except(lamp.number, lamp.except)
      frame(viewpoint, places, fresh)
    } finally fresh.close()
  }

  /** frames till nothing waits and no size changes
   *
   * @return how many */
  def settle(viewpoint: Viewpoint): Int = {
    var frames = 1
    frame(viewpoint)
    while (drawn > 0 || maps.report.waiting > 0 || maps.lamps.exists(_.fading > 0)) {
      frame(viewpoint)
      frames += 1
      require(frames < 500, "the maps are drawn for ever")
    }
    frames
  }

  override def close(): Unit = scope.close()
}
