package me.kright.prostor.bench

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.*
import me.kright.prostor.view.Displays
import me.kright.prostor.model.{LinearColor, Material, Model, Placement}
import me.kright.prostor.monitors.{MonitorCount, MonitorRig}
import me.kright.prostor.tone.{MonitorChart, Screen}
import me.kright.prostor.scene.TestShapes
import me.kright.prostor.sky.{Clouds, EarthSky, Planet}
import me.kright.prostor.vulkan.{VulkanFormat, VulkanSignal}

import scala.collection.immutable.ArraySeq

/** a car on the street of the examples, seen from behind and from its seat, by all that a player may set */
object DriveScenes {
  private def afternoon: EarthSky = BenchSky(height = 0.6, aside = 1.0)

  private def late: EarthSky = BenchSky(height = -0.12, aside = 0.2)

  private def monitors: Displays = Displays.row(count = 3, width = 0.6, height = 0.34, distance = 0.6, turn = 0.9, gap = 0.02)

  private def behind(name: String, shows: String, sky: => EarthSky = afternoon, settings: AppSettings = AppSettings(), screen: Screen = Screen.neutral,
                     isTimed: Boolean = false, hasLines: Boolean = false): BenchScene =
    new BenchScene(name, shows, settings = settings, isTimed = isTimed, environment = _ => sky)((app, _) => {
      app.settings = app.settings.withScreen(app.windows(0).display, screen)
      val street = new DrivenStreet(app)
      val eye = new AppEye(app)
      app.marks.sun = hasLines
      app.marks.boxes = hasLines
      () => {
        eye.follow()
        street.drive()
        BenchView(app.look(street.behind))
      }
    })

  private def inside(name: String, shows: String, sky: => EarthSky, displays: Int = 1, isTimed: Boolean = false): BenchScene = {
    val views = if (displays == 1) Displays.single(fovY = 1.3, aspect = 1.6) else Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.62)
    val (width, height) = if (displays == 1) (960, 600) else (2560 * displays, 1440)
    throughGlass(name, shows, sky, views, width, height, isTimed)
  }

  private def throughGlass(name: String, shows: String, sky: => EarthSky, views: Displays, width: Int, height: Int, isTimed: Boolean,
                           change: DrivenStreet => () => Unit = _ => () => ()): BenchScene = {
    new BenchScene(name, shows, width, height, views.screens.size, isTimed = isTimed, environment = _ => sky)((app, _) => {
      val street = new DrivenStreet(app)
      val eye = new AppEye(app)
      val changeFrame = change(street)
      () => {
        eye.follow()
        street.drive()
        changeFrame()
        BenchView(app.look(street.seat, views))
      }
    })
  }

  private val frames = new BenchScene("cabin-frames", "three monitors at dusk, two frames of 8 mm at each corner, and a lamp behind one, whose halo is on both sides of it", 2560 * 3, 1440, displays = 3,
    settings = AppSettings(border = 64), isTimed = true, environment = _ => late)((app, models) => {
    val street = new DrivenStreet(app)
    val lamp = app.build("lamp")(
      Model(TestShapes.sphere(rings = 12), Material("lamp", baseColor = LinearColor(0, 0, 0), emission = LinearColor(3e5, 2e5, 1e5))))
    val eye = new AppEye(app)
    val turn = Math.toRadians(30.2)
    val rig = MonitorRig(MonitorCount.Three, width = 0.526, distance = 0.541, leftTurn = turn, rightTurn = turn, frame = 0.008, eyesUp = 0.048)
    val screens = rig.displays(app.canvas.images.windows).screens
    val (left, right) = (screens(1).pointAt(1, 0), screens(2).pointAt(-1, 0))
    val between = left + (right - left) * 0.5
    () => {
      eye.follow()
      street.drive()
      app.scene.move(lamp.root, Placement(street.seat.geometric(Placement.at(between.x * 20, 1, between.z * 20).pose), scale = 0.08))
      BenchView(app.look(street.seat, rig))
    }
  })

  private val chart = new BenchScene("monitor-chart", "rings and lines over three monitors in one window, whose driver hides the frames", 3 * 480 + 2 * 16, 270, displays = 3)((app, _) => {
    import app.given
    app.canvas.tone = app.scope(new MonitorChart(app.glsl))
    val rig = MonitorRig(MonitorCount.Three, distance = 0.6, leftTurn = 0.9, rightTurn = 0.6, frame = 0.01, eyesUp = 0.05, hiddenPixels = 16)
    () => BenchView(app.look(Pga3dMotor.id, rig))
  })

  val all: ArraySeq[BenchScene] = ArraySeq(
    behind("drive", "a car with moving wheels between houses, by the sky of the earth", isTimed = true),
    behind("drive-lines", "lines over it: up to where the levels of the sun's shadow are read, and the precise box of the cabin", hasLines = true),
    behind("drive-late", "its lamps at dusk: emission, glare", late),
    behind("drive-low-sun", "an eye that is used to the orange light of a low sun by three quarters", BenchSky(height = 0.06, aside = -2.2), AppSettings(eye = EyeSettings(colorShare = 0.75))),
    behind("drive-fog", "a fog that thins out with height", sky = BenchSky(height = 0.6, aside = 1.0, Planet.earth.foggy(visibility = 150, scaleHeight = 30))),
    behind("clouds", "clouds over it, their shadow on the street and on the haze", BenchSky(height = 0.6, aside = 1.0, clouds = Clouds()), isTimed = true),
    behind("clouds-low-sun", "more of them, lit from below by a sun near the horizon", BenchSky(height = 0.04, aside = 0.5, clouds = Clouds(cover = 0.7))),
    inside("clouds-three", "from the seat on three displays, 7680x1440: one sky over the seams, in the mirrors and in the glass", BenchSky(height = 0.6, aside = 1.0, clouds = Clouds()), displays = 3, isTimed = true),
    inside("cabin", "from its seat through the glass", afternoon),
    inside("cabin-three", "the same at dusk on three displays, 7680x1440: glass sorted once for all, over a seam", late, displays = 3, isTimed = true),
    frames,
    chart,
    throughGlass("mirrors", "the mirrors of the car as one display shows them", afternoon, Displays.single(fovY = 1.3, aspect = 1.6), 1280, 800, isTimed = true),
    throughGlass("mirrors-aimed", "two of them reflect elsewhere than their meshes look, otherwise in each frame", afternoon, Displays.single(fovY = 1.3, aspect = 1.6), 1280, 800, isTimed = true, street => () => street.aimMirrors()),
    throughGlass("mirrors-three", "the same on three monitors with borders between them, a lamp with its glare in a mirror", late,
      monitors, 7680, 1440, isTimed = true),
    throughGlass("mirrors-row", "nine cars before that of the viewer, whose small mirrors give way to the sky, and a picture of the cabin mirror of 1024 pixels at most", afternoon, monitors, 7680, 1440, isTimed = true, _.leadRow(9)),

    behind("one-sample", "1 sample a pixel: drawn into the resolved picture, versions switch at once", settings = AppSettings(samples = 1)),
    behind("eight-samples", "8 samples a pixel, or as many as there are", settings = AppSettings(samples = 8)),
    behind("small-floats", "B10G11R11Float, rounded by the shader", settings = AppSettings(color = VulkanFormat.B10G11R11Float)),
    behind("scaled", "seven tenths of the pixels, stretched over the window", settings = AppSettings(scale = 0.7)),
    behind("coarse", "versions by 6 pixels, switched at once, no glare", late, AppSettings(lodPixels = 6, lodBand = 0, eye = EyeSettings(glare = 0))),
    behind("ten-bits", "sRGB of 10 bits of a screen that is corrected, with the pattern against bands", late, AppSettings(hidesBands = true),
      Screen(VulkanSignal.Srgb10, black = 0.2, gamma = 1.2, saturation = 0.8, blue = 0.9)),
    behind("hdr", "a screen of HDR, 1000 cd/m2", late, screen = Screen(VulkanSignal.Hdr10, peak = 1000)))
}
