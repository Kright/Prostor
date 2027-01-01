package me.kright.prostor.scenery.houses

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp, ProstorAppTests}
import me.kright.prostor.model.*
import me.kright.prostor.region.{GroundPoint, RegionCell}
import me.kright.prostor.scenery.{CellDetail, HouseLamps, HouseLayer, HouseStyle, ShownCell, WallStuff}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.{VulkanFormat, VulkanPhysicalDevice, VulkanValidation}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** One wall of 420 by 360 metres, looked at over the houses that its panes mirror. */
class HouseMaterialSuite extends ProstorAppTests {
  private val (width, height) = (160, 90)

  private def night: Environment = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))

  private def withWall[T](style: HouseStyle, card: VulkanPhysicalDevice, environment: Environment = ClearNoon())(look: (ProstorApp, HouseLamps) => T): T = withWall(style, card, environment, isSight = false)(look)

  private def withWall[T](style: HouseStyle, card: VulkanPhysicalDevice, environment: Environment, isSight: Boolean)(look: (ProstorApp, HouseLamps) => T): T = {
    Using.resource(new ProstorApp("test", width, height, new HeadlessRun(Int.MaxValue, loadsAtOnce = true), environment = environment, types = HouseLayer.types,
      validation = VulkanValidation.Core, card = sameAs(card), executor = _.run(), cache = null, startWith = _ => AppSettings(color = VulkanFormat.Rgba16Float))) { app =>
      val lamps = new HouseLamps(app)
      val code = HouseCode(LinearColor(0.4, 0.36, 0.3), chance = 77, style.ordinal, FloorKind.Upper, bay = 3, storey = 3, floors = 120)
      val mesh = new HouseMesh(GroundPoint(0, 0))
      mesh.isSight = isSight
      mesh.face(code, FlatArray(Pga3dPoint(-210, 0, 0), Pga3dPoint(210, 0, 0), Pga3dPoint(210, 360, 0), Pga3dPoint(-210, 360, 0)), (right, up) => Uv(right / 3, up))
      val wall = Using.resource(Arena.ofShared())(memory => app.scene.load(Model(mesh.mesh("wall")(using memory), HouseMaterial.material)))
      lamps.arrived(ShownCell(WorldCell(0, 0, RegionCell.side), CellDetail.Near), ArraySeq(app.scene.add(wall, Placement.id)))
      app.exposure = 1
      look(app, lamps)
    }
  }

  /** the light of each pixel, cd/m² of green
   *
   * @param metres of the wall that are seen, from side to side */
  private def nits(app: ProstorApp, metres: Double): ArraySeq[Double] = {
    import app.given
    val far = 600.0
    val camera = new FlyingCamera(Pga3dPoint(0, 181, far))
    camera.lookAt(Pga3dPoint(0, 181, 0))
    for (_ <- 0 until 4) {
      assert(app.nextFrame())
      app.draw(app.look(camera.pose, fovY = 2 * Math.atan(0.5 * metres * height / width / far)))
    }
    val pixels = HdrTestPixels.of(app.picture)
    ArraySeq.tabulate(width * height)(i => pixels.nits(i % width, i / width).g)
  }

  private def mean(of: ArraySeq[Double]): Double = of.sum / of.length

  cardTest("a facade far off is as bright as near by, and has no windows that flicker: they go over into their mean") { card =>
    for (style <- HouseStyle.values if style.stuff != WallStuff.Glass) withWall(style, card) { (app, _) =>
      val (near, far) = (nits(app, metres = 30), nits(app, metres = 400))
      info(f"$style: near ${mean(near)}%.0f cd/m², far ${mean(far)}%.0f, from ${far.min}%.0f to ${far.max}%.0f")
      assert(Math.abs(mean(far) / mean(near) - 1) < 0.12 && far.max < 1.5 * far.min, style)
    }
  }

  cardTest("a sight shines in the evening from below upwards, and late at night it is dark") { card =>
    withWall(HouseStyle.Church, card, night, isSight = true) { (app, lamps) =>
      def rows(hour: Double): ArraySeq[Double] = {
        lamps.follow(app.look(Pga3dMotor.id), dt = 0.02, hour)
        val pixels = nits(app, metres = 640)
        ArraySeq.tabulate(height)(row => mean(pixels.slice(row * width + width / 3, (row + 1) * width - width / 3)))
      }
      val evening = rows(22)
      // the picture is 360 m high, as the wall
      val (low, middle) = (evening.slice(height - 5, height - 1).max, evening(height / 2))
      info(f"$low%.2f cd/m² at the foot, $middle%.3f half way up")
      assert(low > 0.1 && middle < 0.4 * low)
      assert(rows(3).max < 0.1 * low)
    }
  }

  cardTest("in the evening a third of the homes has light, late at night a few") { card =>
    withWall(HouseStyle.Modern, card, night) { (app, lamps) =>
      def lit(hour: Double): Double = {
        lamps.follow(app.look(Pga3dMotor.id), dt = 0.02, hour)
        val pixels = nits(app, metres = 90)
        pixels.count(_ > 0.2).toDouble / pixels.length
      }
      // of the wall some third is glass
      val (evening, late) = (lit(21), lit(3))
      info(f"$evening%.3f of the wall shines at 21, $late%.3f at 3")
      assert(evening > 0.06 && evening < 0.2 && late < 0.4 * evening && late > 0)
    }
  }
}
