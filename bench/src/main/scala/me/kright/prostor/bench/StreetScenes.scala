package me.kright.prostor.bench

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.{AppEye, AppSettings, ProstorApp}
import me.kright.prostor.view.{Environment, Exposure, TestCameras, Viewpoint}
import me.kright.prostor.light.{LightSettings, ShadowFilter, SunShadows}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.{SceneNode, SceneView, TestStreet}
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.vulkan.VulkanFormat

import scala.collection.immutable.ArraySeq

/** The road through a wood of [[TestStreet]]: 10 000 objects of models from files, forty cars of which drive. */
object StreetScenes {
  private def noon(models: BenchModels): Environment = models.street.environment

  private def night: EarthSky = BenchSky(height = -0.5, aside = 0.4, moon = BenchSky.towards(height = 0.5, aside = 0.5))

  /** no more of it than the table of `scene/DESIGN.md` has a line for
   *
   * @param change of what stands there */
  private def street(name: String, shows: String, displays: Int = 1, isTimed: Boolean = false, isUsual: Boolean = true, settings: AppSettings = AppSettings())
                    (change: ProstorApp => Unit = _ => ()): BenchScene = {
    val (width, height) = if (displays == 1) (1280, 800) else (2560 * displays, 1440)
    new BenchScene(name, shows, width, height, displays, settings = settings, isTimed = isTimed, isUsual = isUsual, environment = noon)((app, models) => {
      val cars = new StreetCars(app, models.street)
      app.exposure = Exposure.ofEv100(14)
      change(app)
      val viewpoint = lookingFrom(TestStreet.driver(2), displays, width, height)
      () => {
        cars.drive()
        BenchView(viewpoint)
      }
    })
  }

  private def atHour(name: String, shows: String, sky: => EarthSky, displays: Int = 1, isTimed: Boolean = false): BenchScene = {
    val (width, height) = if (displays == 1) (1280, 800) else (2560 * displays, 1440)
    new BenchScene(name, shows, width, height, displays, isTimed = isTimed, environment = _ => sky)((app, models) => {
      val cars = new StreetCars(app, models.street)
      val eye = new AppEye(app)
      val viewpoint = lookingFrom(TestStreet.driver(20), displays, width, height)
      () => {
        eye.follow()
        cars.drive()
        BenchView(viewpoint)
      }
    })
  }

  private def lookingFrom(pose: Pga3dMotor, displays: Int, width: Int, height: Int): Viewpoint =
    if (displays == 1) TestStreet.oneDisplay(pose, width, height) else TestCameras.cockpit(pose, width / displays, height)

  private def green(app: ProstorApp): ArraySeq[SceneNode] = app.scene.roots.filter(root => root.name == "tree" || root.name == "bush")

  private def finest(app: ProstorApp): Unit = app.scene.roots.foreach(app.scene.fixVersion(_, 0))

  private def withoutTrees(app: ProstorApp): Unit = green(app).foreach(app.scene.show(_, isShown = false))

  private def withPenumbra: AppSettings = AppSettings(light = LightSettings(sun = SunShadows(filter = ShadowFilter.Penumbra)))

  private def ofThree(name: String): String = s"$name-three"

  /** for the table of `view/DESIGN.md` */
  private def of(name: String, settings: AppSettings): BenchScene =
    street(s"street-$name", "what the picture costs of a frame that is dear", isUsual = false, settings = settings)()

  /** numbers in place of light */
  private def viewed(view: SceneView, isUsual: Boolean = false): BenchScene =
    street(s"street-view-${view.toString.toLowerCase}", s"${view.title}, in place of light", isUsual = isUsual)(_.view = view)

  private val whole: ArraySeq[BenchScene] = ArraySeq(
    street("street", "a road through a wood by day, with cars that drive: culling, versions, cut-outs, textures from files", isTimed = true)(),
    street(ofThree("street"), "the same on three displays, 7680x1440: a list for each, seams, the finest display chooses the versions", displays = 3, isTimed = true)(),
    street("street-penumbra", "edges of shadows as wide as the sun makes them", isTimed = true, settings = withPenumbra)(),
    street(ofThree("street-penumbra"), "the same on three displays", displays = 3, isUsual = false, settings = withPenumbra)(),
    street("street-finest", "the finest versions alone, fixed")(finest),
    street(ofThree("street-finest"), "the same on three displays", displays = 3, isUsual = false)(finest),
    street("street-bare", "without trees and bushes, hidden", isUsual = false)(withoutTrees),
    street(ofThree("street-bare"), "the same on three displays", displays = 3, isUsual = false)(withoutTrees),
    atHour("street-low-sun", "a sun 4 degrees high ahead: the air reddens it, an eye with glare looks into it", BenchSky(height = 0.07, aside = 0.15)),
    atHour("street-dusk", "the sun 5 degrees under the horizon: the sky alone", BenchSky(height = -0.09, aside = 0.4)),
    atHour("street-night", "a moon, lamps of lanterns, colours of the dark, a halo", night, isTimed = true),
    atHour(ofThree("street-night"), "the glare and the meter over three displays", night, displays = 3),
    viewed(SceneView.Overdraw, isUsual = true),
    viewed(SceneView.Layers),
    viewed(SceneView.Triangles),
    viewed(SceneView.Versions, isUsual = true),
    viewed(SceneView.Normals),
    viewed(SceneView.SunMaps),
    viewed(SceneView.Texels),
    street("street-lines", "balls around what is behind other things, by lines")(_.marks.covered = true),
    of("one-sample", AppSettings(samples = 1)),
    of("two-samples", AppSettings(samples = 2)),
    of("eight-samples", AppSettings(samples = 8)),
    of("small-floats", AppSettings(color = VulkanFormat.B10G11R11Float)))

  val all: ArraySeq[BenchScene] = whole ++ ArraySeq("street", "street-finest").flatMap(name => whole.filter(scene => scene.name == name || scene.name == ofThree(name))).map(_.withMeshlets())
}


/** they drive on from frame to frame, always the same way */
private final class StreetCars(app: ProstorApp, street: TestStreet) {
  private val cars = street.fill(app.scene)
  private val starts = cars.map(_.places(0))

  def drive(): Unit = {
    val metres = 0.01 * (app.frameNumber % 50)
    for ((car, start) <- cars.zip(starts)) app.scene.move(car, Placement.at(0, 0, metres) * start)
  }
}
