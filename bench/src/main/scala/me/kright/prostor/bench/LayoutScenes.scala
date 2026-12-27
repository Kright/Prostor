package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.view.Exposure
import me.kright.prostor.scenefile.Layout
import me.kright.prostor.sky.{EarthSky, Heavens}

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** what stands by a file */
object LayoutScenes {
  private val yard = new BenchScene("yard", "a layout: its models, one of them in two colours, boxes, lamps and the hour of its sky, and a thing that is changed while it stands",
    environment = _ => new EarthSky(Heavens.over(latitude = 0, dayOfYear = 80, solarHour = 12)))((app, _) => {
    val yard = app.stand(Layout.read(Path.of("examples/yard/yard.jsonl")))
    app.exposure = Exposure.ofEv100(4)
    val view = app.look(yard.layout.thing("start").place.pose)
    () => {
      if (app.frameNumber == 4) {
        val top = yard.layout.thing("block-top")
        yard.show(yard.layout.withThing(top.copy(shape = top.shape.nn.resized(Pga3dVector(0.8, 0.8, 0.8)))))
      }
      BenchView(view)
    }
  })

  private val blockout = new BenchScene("blockout", "a street of shapes, built in the editor: boxes, ramps, cylinders, cones and balls of sizes of their own, with lines a metre apart, and a car read from a file",
    environment = _ => new EarthSky(Heavens.over(latitude = 0, dayOfYear = 80, solarHour = 12)))((app, _) => {
    val street = app.stand(Layout.read(Path.of("examples/yard/blockout.jsonl")))
    val view = app.look(street.layout.thing("start").place.pose)
    () => BenchView(view)
  })

  private val grid = new BenchScene("floor-grid", "lines at each metre of the floor over what is shown, hidden by what stands on it, to the horizon", width = 2560, height = 1440, isTimed = true,
    environment = _ => new EarthSky(Heavens.over(latitude = 0, dayOfYear = 80, solarHour = 12)))((app, _) => {
    app.stand(Layout.read(Path.of("examples/yard/yard.jsonl")))
    app.exposure = Exposure.ofEv100(4)
    app.floorGrid.isShown = true
    val camera = new OrbitCamera(OrbitView.looking(from = Pga3dPoint(-20, 3, 14), to = Pga3dPoint(0, 0, 5)))
    () => BenchView(app.look(camera.pose))
  })

  private val lamps = new BenchScene("layout-lamps", "lamps that are things of a layout: a cone with a wide fall, one with a sharp edge and a colour, one that falls from its axis, all around, one of a short reach; the first is opened while it stands",
    environment = _ => new EarthSky(Heavens.over(latitude = 0, dayOfYear = 80, solarHour = 12)))((app, _) => {
    val yard = app.stand(Layout.read(Path.of("examples/yard/lamps.jsonl")))
    app.exposure = Exposure.ofEv100(3)
    val view = app.look(yard.layout.thing("start").place.pose)
    () => {
      if (app.frameNumber == 4) {
        val door = yard.layout.thing("lamp-door")
        yard.show(yard.layout.withThing(door.copy(lamp = door.lamp.nn.opened(1))))
      }
      BenchView(view)
    }
  })

  val all: ArraySeq[BenchScene] = ArraySeq(yard, blockout, grid, lamps)
}
