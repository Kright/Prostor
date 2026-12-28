package me.kright.prostor.examples.islands

import imgui.ImGui
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.acoustics.{AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.engine.*
import me.kright.prostor.examples.sounds.DemoSound
import me.kright.prostor.nature.Noise
import me.kright.prostor.view.{Radiance, SeenPixel}
import me.kright.prostor.glfw.{GlfwException, GlfwTestInput, GlfwTestWindow}
import me.kright.prostor.model.Placement
import me.kright.prostor.monitors.WindowSpread
import me.kright.prostor.sky.Clouds
import me.kright.prostor.sound.{SoundDevice, SoundWorld}
import me.kright.prostor.vulkan.VulkanValidation
import org.lwjgl.glfw.GLFW.*

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import scala.collection.mutable
import scala.util.Using

class IslandsSuite extends ExampleTests {
  cardTest("islands: the plane comes through the first ring by itself, over the ground that is drawn, towards a sea with waves") { card =>
    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    val app = new ProstorApp("test", 480, 270, new HeadlessRun(frames = 8), environment = smoke, types = IslandsGame.types, startWith = _.nearest(IslandsGame.settings),
      panels = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null)
    Using.resource(app) { app =>
      val game = new IslandsGame(app, sky, smoke, new Archipelago, isDemo = true)
      while (game.race.seconds < 20) game.race.step(Pilot.stick(game.race.flight, game.race.wayAhead, throttle = 0.9), dt = 1.0 / 120)
      game.play()
      assert(game.race.passed == 1 && !game.race.isCrashed && game.race.seconds > 20.1)

      val seen = for (x <- 10 until 480 by 20; y <- 100 until 270 by 10; pixel = app.pixel(x, y) if pixel.distance > 20 && pixel.distance < 420 &&
        !game.race.rings.exists(ring => (ring.center - pixel.place.nn).norm < Ring.radius + 3)) yield pixel
      val (sea, land) = seen.partition(pixel => game.ground.hills.height(pixel.place.nn.x, pixel.place.nn.z) < -1)
      assert(sea.size > 30 && land.size > 10)
      // the depth of a pixel is that of its farthest sample, by which a flat sea is off by half a metre at 400 m
      def isAt(pixel: SeenPixel, height: Double): Boolean = Math.abs(pixel.place.nn.y - height) < 1
      assert(sea.forall(isAt(_, 0)))
      assert(land.count(pixel => isAt(pixel, game.ground.surface(pixel.place.nn.x, pixel.place.nn.z))) > 0.6 * land.size, "the others are trees and houses")
      val light = sea.map(_.radiance.g)
      assert(light.max > 1.2 * light.min, "flat water would shine evenly")
    }
  }

  cardTest("islands: in a pause the world stands and the free camera flies; its keys and its mouse are none of the plane's; R begins anew, = is twice as fast") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("two minutes on a processor, and the program is the same on every card")

    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    var game: IslandsGame | Null = null
    var app: ProstorApp | Null = null
    val seen = mutable.Map[Long, Seen]()
    val keys = Map(GLFW_KEY_0 -> Set(11L, 41L), GLFW_KEY_C -> Set(21L, 51L), GLFW_KEY_W -> (22L to 30L).toSet, GLFW_KEY_D -> (22L to 50L).toSet, GLFW_KEY_R -> Set(55L), GLFW_KEY_EQUAL -> Set(56L))
    val run = new HeadlessRun(frames = 66, script = { (number, input) =>
      if (Set[Long](11, 12, 21, 31, 41, 51, 53, 56, 57, 66).contains(number)) seen(number) = Seen(app.nn, game.nn)
      for ((key, frames) <- keys) input.keys.set(key, isDown = frames.contains(number))
      if (number > 21 && number < 31) input.dx = 8
    })
    Using.resource(new ProstorApp("test", 160, 90, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(IslandsGame.settings), panels = true,
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
      app = opened
      game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false)
      game.nn.play()
    }

    assert(seen(11).seconds > 0.1 && seen(11).flown > 10)
    assert(seen(12).seconds == seen(21).seconds && seen(12).plane == seen(21).plane)
    val differences = seen(12).light.lazyZip(seen(21).light).map((a, b) => Math.abs(a.g - b.g) / a.g)
    assert(differences.max < 0.01, "nothing moves")
    assert((seen(31).eye - seen(21).eye).norm > 1.3 && seen(31).look.antiDotI(seen(21).look) < 0.95 && seen(31).plane == seen(21).plane)
    assert(seen(51).seconds > seen(41).seconds + 0.15 && Math.abs(seen(51).plane.axisX.y) < 0.02, "it goes on straight")
    assert((seen(53).look - seen(21).look).norm < 1e-9 && (seen(53).eye - seen(53).plane.origin).norm < 13)
    assert(seen(56).seconds < 0.02 && (seen(56).look - seen(56).plane.axisZ).norm < 0.05)
    assert(Math.abs(seen(66).seconds - seen(57).seconds - 9 * 2 / 60.0) < 1e-6)
  }

  cardTest("islands: the plane is heard, and the menu has a row for the sound") { card =>
    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    Using.Manager { use =>
      val app = use(new ProstorApp("test", 1280, 720, new HeadlessRun(frames = 60, script = (frame, input) => input.keys.set(GLFW_KEY_TAB, isDown = frame == 20)), environment = smoke, types = IslandsGame.types,
        startWith = _.nearest(IslandsGame.settings), panels = true, inspector = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null))
      val acoustics = use(new AcousticWorld(AcousticQuality.Light, Ears.Speakers))
      val sound = new DemoSound(new SoundWorld, acoustics)
      val device = use(new SoundDevice(sound.world, keepSeconds = 1, driver = "dummy"))
      new IslandsGame(app, sky, smoke, new Archipelago, isDemo = false, sound = sound).play()
      assert(device.last.peak > 0.001 && device.refusal == null)
    }.get
  }

  test("islands: from each sight of the menu the plane flies on for a while after the look") {
    val race = new Race(new Archipelago)
    for (sight <- Sight.values if !sight.isOnField) {
      race.fly(Placement.looking(sight.place, sight.place + sight.look))
      def stick: Stick = if (sight.looksAside) Stick(0, 0, 0, throttle = 0.9) else Pilot.stick(race.flight, sight.look.normalizedByNorm, throttle = 0.9)

      for (_ <- 0 until 12 * 120) race.step(stick, dt = 1.0 / 120)
      assert(!race.isCrashed, sight.title)
    }
  }

  test("islands: the list of keys has those that act: no key of the plane beside the free camera, and the way that is not on to change to") {
    def keys(isFree: Boolean = false, isDemo: Boolean = false, steering: Steering = Steering.ByMouse, hasThree: Boolean = false): Seq[String] =
      FlightKeys.of(isFree, isDemo, steering, hasThree).flatMap(_.keys).map(_._1)

    assert(keys().contains("mouse") && keys().contains("2") && !keys().contains("1"))
    assert(keys(steering = Steering.ByKeys).contains("1") && !keys(steering = Steering.ByKeys).contains("2") && !keys(steering = Steering.ByKeys).contains("mouse"))
    assert(!keys(isFree = true).contains("R") && !keys(isDemo = true).contains("W  S"))
    for (all <- Seq(keys(), keys(isFree = true), keys(isDemo = true))) assert(Seq("[  ]", "F2", "F3", "C", "P").forall(all.contains))
    assert(FlightKeys.first.exists((key, what) => key == "M" && what.contains("field of view")))
    assert(keys(hasThree = true).contains("F11") && !keys().contains("F11") && keys().contains("F11  F12"))
  }

  cardTest("islands: the wheel moves the camera nearer to the plane and farther, never into it or under the sea, through R and the free camera, where it is the speed; P and Pause pause") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("a minute on a processor, and the program is the same on every card")

    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    val far = mutable.Map[Long, Double]()
    val isPaused = mutable.Map[Long, Boolean]()
    val keys = Map(GLFW_KEY_R -> Set(200L), GLFW_KEY_C -> Set(210L, 220L), GLFW_KEY_P -> Set(300L), GLFW_KEY_PAUSE -> Set(303L))
    val run = new HeadlessRun(frames = 310, script = { (number, input) =>
      for ((key, frames) <- keys) input.keys.set(key, isDown = frames.contains(number))
      input.wheel = if (number == 5) 1 else if (number >= 80 && number < 90) 20 else if (number >= 140 && number < 150 || number == 212) -20 else 0
    })
    Using.resource(new ProstorApp("test", 160, 90, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(IslandsGame.settings),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
      val game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false)
      game.play { () =>
        val plane = game.race.flight.position
        val eye = game.camera.pose(plane).origin
        far(opened.frameNumber) = (eye - plane).norm
        isPaused(opened.frameNumber) = game.time.isPaused
        assert(eye.y > 1)
      }
    }
    assert(Math.abs(far(4) - 12.2) < 0.1 && far(6) < far(4) && far(6) > far(70) + 0.5 && Math.abs(far(70) - 12.2 * 0.85) < 0.1)
    assert(Math.abs(far(139) - 7.1) < 0.1 && far(199) > 90 && far(199) < 105 && far(205) > 90 && far(222) > 90)
    assert(isPaused(300) && isPaused(302) && !isPaused(303))
  }

  cardTest("islands: the plane leaves a faint trail of smoke, one of an air show if asked, which stands in a pause, begins anew after a jump and goes its way when T has switched it off") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("a minute on a processor, and the program is the same on every card")

    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    var game: IslandsGame | Null = null
    val puffs = mutable.Map[Long, Int]()
    val keys = Map(GLFW_KEY_P -> Set(130L, 160L, 200L, 230L), GLFW_KEY_T -> Set(260L), GLFW_KEY_R -> Set(320L))
    val lit = mutable.Map[Long, Radiance]()
    val run = new HeadlessRun(frames = 330, script = { (number, input) =>
      for ((key, frames) <- keys) input.keys.set(key, isDown = frames.contains(number))
      puffs(number) = smoke.puffCount
      if (number == 150 || number == 220) game.nn.trail.forget()
      if (number == 160) game.nn.trail.thickness = PlaneTrail.ofAirShow
      if (number == 300) game.nn.go(Sight.Sea)
    })
    Using.resource(new ProstorApp("test", 160, 90, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(IslandsGame.settings),
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
      game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false)
      game.nn.play { () =>
        if (Set[Long](145, 155, 215, 225).contains(opened.frameNumber)) lit(opened.frameNumber) = opened.pixel(80, 78).radiance
      }
    }
    assert(puffs(129) > 200 && puffs(149) == puffs(140) && puffs(155) == 0 && puffs(190) > puffs(165))
    val faint = Math.abs(lit(145).g / lit(155).g - 1)
    val ofAirShow = Math.abs(lit(215).g / lit(225).g - 1)
    info(s"the light behind the plane is another by $faint, $ofAirShow with that of an air show")
    assert(faint > 0.1 && faint < 0.5 && ofAirShow > 2 * faint)
    assert(puffs(299) > 20 && puffs(299) <= puffs(265))
    assert(puffs(305) < 5 && !game.nn.trail.isOn)
  }

  cardTest("islands: the congratulation goes away by itself, in a pause and with the free camera too, and at once with R") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("a minute on a processor, and the program is the same on every card")

    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    var game: IslandsGame | Null = null
    val keys = Map(GLFW_KEY_P -> Set(20L, 400L), GLFW_KEY_C -> Set(30L), GLFW_KEY_R -> Set(410L, 430L))
    val shown = mutable.HashSet[Long]()
    val run = new HeadlessRun(frames = 700, script = { (number, input) =>
      for ((key, frames) <- keys) input.keys.set(key, isDown = frames.contains(number))
      if (number == 10 || number == 420) game.nn.race.passed = 10
    })
    Using.resource(new ProstorApp("test", 160, 90, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(IslandsGame.settings), panels = true,
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
      game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false)
      game.nn.play(() => if (game.nn.congratulation.isShown) shown += opened.frameNumber)
    }
    val (first, second) = shown.partition(_ < 400)
    assert(first.min == 10 && Math.abs(first.max - 249) <= 1 && first.size == first.max - 9)
    assert(second == (420L until 430L).toSet)
  }

  cardTest("islands: the hour goes on by the race until it is turned by hand, and then R leaves it; the menu lets the mouse go, a sight has its hour, its place and its eye, and R on the strip stays there") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("a minute on a processor, and the program is the same on every card")

    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    val clock = sky.clock.nn
    var game: IslandsGame | Null = null
    val keys = Map(GLFW_KEY_R -> Set(10L, 30L, 58L), GLFW_KEY_RIGHT_BRACKET -> (15L to 25L).toSet, GLFW_KEY_TAB -> Set(40L, 45L))
    val hours = mutable.Map[Long, Double]()
    val pointers = mutable.Map[Long, Boolean]()
    val run = new HeadlessRun(frames = 70, script = { (number, input) =>
      for ((key, frames) <- keys) input.keys.set(key, isDown = frames.contains(number))
      hours(number) = clock.solarHour
      if (number == 50) game.nn.go(Sight.Stars)
      if (number == 52) game.nn.go(Sight.Reflections)
      if (number == 54) {
        val position = game.nn.race.flight.position
        assert(game.nn.hands.steering == Steering.ByKeys && Math.abs((game.nn.camera.pose(position).origin - position).norm - 7.1) < 0.1)
        game.nn.go(Sight.Stars)
        assert(game.nn.hands.steering == Steering.ByMouse)
        game.nn.go(Sight.Final)
        assert(game.nn.hands.throttle == Sight.Final.throttle)
        game.nn.go(Sight.TakeOff)
        game.nn.race.fly(Placement.looking(Sight.Sea.place, Sight.Sea.place + Sight.Sea.look))
      }
      if (number == 60) {
        assert(game.nn.race.flight.isOnWheels && game.nn.hands.throttle == 0)
        game.nn.beginAnew()
        assert(!game.nn.race.flight.isOnWheels && game.nn.hands.throttle == Hands.usualThrottle)
        game.nn.go(Sight.Stars)
      }
      if (number == 65) game.nn.giveBackEvening()
      if (number == 64) {
        assert(sky.heavens.sun.y < -0.5 && clock.isByHand && !game.nn.areLampsOn && sky.clouds.nn.cover < 0.1)
        assert((game.nn.race.flight.position - Sight.Stars.place).norm < 40 && game.nn.camera.look.y > 0.2)
      }
    })
    Using.resource(new ProstorApp("test", 160, 90, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(IslandsGame.settings), panels = true,
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
      game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false)
      game.nn.play(() => {
        pointers(opened.frameNumber) = opened.input.needsPointer
        if (opened.frameNumber == 63) assert(game.nn.eye.adaptation.leastNits < 0.01)
        assert(opened.settings.eye.leastNits == IslandsGame.settings.eye.leastNits)
      })
      assert(game.nn.eye.adaptation.leastNits == IslandsGame.settings.eye.leastNits)
    }
    assert(hours(9) > IslandsGame.startHour && hours(11) < hours(9))
    assert(hours(28) > IslandsGame.startHour + 0.15 && hours(35) >= hours(28))
    assert(!pointers(39) && pointers(40) && pointers(44) && !pointers(45))
    assert(!clock.isByHand && Math.abs(clock.solarHour - IslandsGame.startHour) < 0.05 && clock.dayOfYear == 258)
  }

  cardTest("islands: what is switched is changed in the picture and has its time beside that of before, until something else is; other clouds of another sight can be switched off too") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("a minute on a processor, and the program is the same on every card")

    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    var game: IslandsGame | Null = null
    var app: ProstorApp | Null = null
    val pictures = mutable.Map[Long, Seq[Radiance]]()
    val run = new HeadlessRun(frames = 540, script = { (number, _) =>
      def it: Comparisons = game.nn.comparisons
      if (Set[Long](60, 120, 200, 260, 320).contains(number)) pictures(number) = Seen(app.nn, game.nn).light
      number match {
        case 10 =>
          game.nn.go(Sight.Morning)
          game.nn.time.isPaused = true
        case 60 =>
          assert(it.shadows.times(2) > 0 && it.shadows.times(0).isNaN && it.clouds.times(1) > 0)
          it.shadows.choose(0)
        case 120 =>
          assert(it.shadows.times(0) > 0 && it.shadows.times(2) > 0 && it.shadows.chosen() == 0 && it.clouds.times(1) > 0)
          it.shadows.choose(2)
        case 200 => it.clouds.choose(0)
        case 260 =>
          assert(it.clouds.times(0) > 0 && it.clouds.times(1) > 0 && it.shadows.times(0).isNaN && it.shadows.times(2) > 0)
          it.clouds.choose(1)
          assert(sky.clouds.nn.cover == Sight.Morning.cover)
        case 320 =>
          it.clouds.choose(0)
          game.nn.go(Sight.Stars)
          assert(it.clouds.chosen() == 1 && it.shadows.times.forall(_.isNaN) && it.clouds.times.forall(_.isNaN))
        case 400 =>
          assert(game.nn.eye.adaptation.leastNits < 0.01 && it.eye.times(1) > 0)
          it.eye.choose(0)
        case 470 =>
          assert(game.nn.eye.adaptation.leastNits == IslandsGame.settings.eye.leastNits && it.eye.times(0) > 0 && it.eye.times(1) > 0)
          it.stars.choose(0)
          assert(!sky.starsFlow && it.stars.chosen() == 0)
          assert(it.twinkling.chosen() == 1)
          it.twinkling.choose(2)
          assert(sky.twinkle == 2 && it.twinkling.chosen() == 2)
          it.display.choose(1)
        case 530 => assert(app.nn.windows(0).shownOn.signal.isHdr && it.display.times(0) > 0 && it.display.times(1) > 0)
        case _ => ()
      }
    })
    Using.resource(new ProstorApp("test", 160, 90, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(IslandsGame.settings), panels = true,
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
      app = opened
      game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false)
      game.nn.play()
    }

    def difference(from: Long, to: Long): Double = pictures(from).lazyZip(pictures(to)).map((a, b) => Math.abs(a.g - b.g) / a.g).max
    assert(difference(60, 120) > 0.2, "shadows")
    assert(difference(60, 200) < 0.05, "as it was")
    assert(difference(200, 260) > 0.2, "clouds")
  }

  cardTest("islands: the picture of the land for rays has the colours of the ground that is drawn, and with rays the plane mirrors it; without them nothing is built; its skin is changed and given back") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("a minute on a processor, and the program is the same on every card")

    val withoutRays = IslandsGame.settings.copy(rays = IslandsGame.settings.rays.copy(perPixel = 0))
    val sky = IslandsGame.sky()
    val smoke = IslandsGame.smoke(sky)
    var game: IslandsGame | Null = null
    var app: ProstorApp | Null = null
    val pictures = mutable.Map[Long, Seq[SeenPixel]]()
    val run = new HeadlessRun(frames = 100, script = { (number, _) =>
      def pixels: Seq[SeenPixel] = for (y <- 5 until 180 by 5; x <- 5 until 320 by 5) yield app.nn.pixel(x, y)
      number match {
        case 3 =>
          game.nn.go(Sight.Noon)
          sky.clouds = Clouds.none
          game.nn.race.fly(Placement.looking(Pga3dPoint(400, 420, 700), Pga3dPoint(0, 300, 0)))
          game.nn.camera.look = Pga3dVector(-0.3, -1, -0.5)
        case 6 => game.nn.time.isPaused = true
        case 40 =>
          pictures(40) = pixels
          game.nn.camera.look = Pga3dVector(-0.3, 0.55, -1)
        case 50 =>
          pictures(50) = pixels
          game.nn.comparisons.skin.choose(1)
        case 55 =>
          pictures(55) = pixels
          game.nn.comparisons.skin.choose(0)
        case 60 =>
          pictures(60) = pixels
          assert(app.nn.rays.nn.bytes == 0)
          game.nn.comparisons.reflections.choose(1)
        case 100 =>
          pictures(100) = pixels
          assert(app.nn.rays.nn.bytes > 0 && app.nn.rays.nn.things > 100)
        case _ => ()
      }
    })
    Using.resource(new ProstorApp("test", 320, 180, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(withoutRays), hasRays = true,
      validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
      app = opened
      game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false)
      Option(game.nn.comparisons.raysRefusal).foreach(cancel(_))
      game.nn.play()
    }

    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val hills = game.nn.ground.hills
      val picture = LandPicture(hills, Noise.image)
      val land = for (pixel <- pictures(40) if pixel.distance > 60; place <- Option(pixel.place) if Math.abs(place.y - hills.height(place.x, place.z)) < 0.5) yield (pixel.radiance, place)

      def shares(color: Seq[Double]): Seq[Double] = color.map(_ / color.sum)

      /** the light of the sun and the air have a colour too, the same for all of the land */
      def error(turned: Boolean): Double = {
        val pairs = for ((light, place) <- land) yield {
          def linear(channel: Int): Double = {
            val (u, v) = ((place.x - hills.x) / 6400, (place.z - hills.z) / 6400)
            Math.pow(Noise.sampled(picture, if (turned) v else u, if (turned) u else v, channel), 2.2)
          }

          (shares(Seq(light.r, light.g, light.b)), shares(Seq(0, 1, 2).map(linear)))
        }
        val tint = for (channel <- 0 until 3) yield pairs.map((seen, painted) => seen(channel) - painted(channel)).sum / pairs.size
        pairs.map((seen, painted) => (0 until 3).map(channel => Math.abs(seen(channel) - painted(channel) - tint(channel))).max).sorted.apply(pairs.size / 2)
      }
      assert(land.size > 300 && error(turned = false) < 0.6 * error(turned = true))
    }

    def changed(from: Long, to: Long): Int =
      pictures(from).zip(pictures(to)).count((before, after) => before.distance < 20 && Math.abs(after.radiance.g / before.radiance.g - 1) > 0.05)

    assert(changed(60, 100) > 15, "rays")
    assert(changed(50, 55) > 40 && changed(50, 60) == 0, "metal and lacquer again")
  }

  /** of a player who has told nothing yet */
  private def newFile(): SettingsFile = {
    val folder = Path.of("target", "islands-settings").toAbsolutePath
    Files.createDirectories(folder)
    new SettingsFile(Files.createTempDirectory(folder, "run").resolve("islands.txt"), IslandsGame.settings)
  }

  private def reread(file: SettingsFile): SettingsFile = new SettingsFile(file.file, file.usual)

  /** the tangent of half the angle of the middle one, as the plane is seen */
  private def halfHeight(app: ProstorApp, game: IslandsGame): Double = {
    val groups = app.look(Pga3dMotor.id, game.camera.fovY).groups
    val camera = groups(groups.size / 2).cameras(0)
    0.5 / (camera.placeOf(Pga3dPoint(0, 0, 1)).get.y - camera.placeOf(Pga3dPoint(0, 1, 1)).get.y)
  }

  cardTest("islands: M opens the screen, where the field of view is set by a click, and so does the first button of the menu, which gives way to it; what was told is there at the next start") { card =>
    if (card.driver.startsWith("llvmpipe")) cancel("a minute on a processor, and the program is the same on every card")

    val file = newFile()

    def fly(frames: Int, keys: Map[Int, Set[Long]] = Map.empty)(act: (Long, ProstorApp) => Unit): Double = {
      val sky = IslandsGame.sky()
      val smoke = IslandsGame.smoke(sky)
      var app: ProstorApp | Null = null
      val run = new HeadlessRun(frames, draws = _ => false, script = { (number, input) =>
        for ((key, pressed) <- keys) input.keys.set(key, isDown = pressed.contains(number))
        if (number > 1) act(number, app.nn)
      })
      val saved = reread(file)
      Using.resource(new ProstorApp("test", 1280, 800, run, environment = smoke, types = IslandsGame.types, startWith = _.nearest(saved.saved), panels = true, inspector = true,
        validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { opened =>
        app = opened
        val game = new IslandsGame(opened, sky, smoke, new Archipelago, isDemo = false, saved)
        var seen = 0.0
        game.play(() => seen = halfHeight(opened, game))
        seen
      }
    }

    def mouse(x: Float, y: Float, isDown: Boolean): Unit = {
      ImGui.getIO.addMousePosEvent(x, y)
      ImGui.getIO.addMouseButtonEvent(0, isDown)
    }

    val usual = fly(frames = 5)((_, _) => ())
    assert(!Files.exists(file.file) && Math.abs(usual - Math.tan(0.475)) < 1e-9)

    var isTold = false
    val told = fly(frames = 200, keys = Map(GLFW_KEY_M -> Set(10L, 190L), GLFW_KEY_TAB -> Set(100L))) { (number, app) =>
      def isShown: Boolean = app.inspecting.nn.shows(AppPanel.Monitors)
      if (number == 10) assert(!isShown && !app.input.needsPointer)
      if (number == 20) assert(isShown && app.input.needsPointer)
      isTold = isTold || app.settings.rigs.values.exists(rig => Option(rig.scaleOfOne).nonEmpty)
      // down the panel, over its sliders
      if (number >= 20 && number < 98) mouse(880, (110 + number / 2 * 4).toFloat, isDown = number % 2 == 0 && !isTold)
      if (number == 100) assert(isShown)
      if (number == 105) assert(!isShown && app.input.needsPointer, "the menu in place of it")
      if (number >= 110 && number < 180) mouse(500, (100 + (number - 110) / 2 * 4).toFloat, isDown = number % 2 == 0 && !isShown)
      if (number == 185) assert(isShown && isTold)
      if (number == 195) assert(!isShown && !app.input.needsPointer, "the menu has gone when it came")
    }
    assert(Math.abs(told - usual) > 0.05)
    assert(reread(file).saved.rigs.size == 1 && Option(reread(file).refusal).isEmpty)
    assert(Math.abs(fly(frames = 5)((_, _) => ()) - told) < 1e-9)
  }

  cardTest("islands: on three monitors a player goes over them by F11, opens the screen by M, sets the field of view by the mouse, and finds all as it was at the next start") { card =>
    assume("1".equals(System.getenv("PROSTOR_FULL_SCREEN")), "it would take the screen: PROSTOR_FULL_SCREEN=1 lets it")
    val file = newFile()

    def fly(steps: (ProstorApp, IslandsGame) => Vector[() => Boolean]): Unit = {
      val sky = IslandsGame.sky()
      val smoke = IslandsGame.smoke(sky)
      val saved = reread(file)
      val made = try new ProstorApp("test", 640, 360, environment = smoke, types = IslandsGame.types, startWith = limits => limits.nearest(saved.saved).copy(vsync = false), panels = true, inspector = true,
        validation = VulkanValidation.Core, card = sameAs(card), windowHints = () => GlfwTestWindow.hint(isVisible = true), cache = null) catch { case e: GlfwException => cancel(e) }
      Using.resource(made) { app =>
        assume(app.monitors.desk.nn.desk.row.nonEmpty, s"no three monitors: ${app.monitors.desk.nn.refusal}")
        val window = app.window.nn
        val game = new IslandsGame(app, sky, smoke, new Archipelago, isDemo = false, saved)
        var left = steps(app, game)
        val until = System.nanoTime() + 60_000_000_000L
        GlfwTestInput.alone(window)(game.play { () =>
          assert(System.nanoTime() < until, s"${left.size} steps are left, ${app.monitors.spread}, ${window.width}x${window.height}")
          if (left.isEmpty) glfwSetWindowShouldClose(window.handle, true)
          else if (left.head()) left = left.tail
        })
      }
    }

    def tap(app: ProstorApp, key: Int): Vector[() => Boolean] =
      for (action <- Vector(GLFW_PRESS, GLFW_RELEASE)) yield () => { GlfwTestInput.key(app.window.nn, key, action); true }

    var told = 0.0
    fly { (app, game) =>
      val window = app.window.nn
      def isTold: Boolean = app.settings.rigs.values.exists(rig => Option(rig.scaleOfThree).nonEmpty)
      var y = 0
      val isSet = () => {
        val panel = app.monitors.panelArea
        val unit = Math.min(13.0, panel.width / 122.0)
        // down over the sliders, from under the buttons that take the window away from the three
        GlfwTestInput.move(window, panel.x + 70 * unit + 116, 190 + y / 2 * 4)
        GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, if (y % 2 == 0 && !isTold) GLFW_PRESS else GLFW_RELEASE)
        y += 1
        isTold
      }
      Vector(() => app.isWorldReady && !app.loading.isGoingOn) ++ tap(app, GLFW_KEY_F11) ++ Vector(() => app.width == app.monitors.desk.nn.desk.own.nn.width) ++ tap(app, GLFW_KEY_F11) ++
        Vector(() => app.monitors.isOverThree && app.look(Pga3dMotor.id).groups.size == 3) ++ tap(app, GLFW_KEY_M) ++
        Vector(() => app.inspecting.nn.shows(AppPanel.Monitors), isSet, () => { GlfwTestInput.button(window, GLFW_MOUSE_BUTTON_LEFT, GLFW_RELEASE); true }) ++ tap(app, GLFW_KEY_M) ++
        Vector(() => !app.input.needsPointer, () => reread(file).saved == file.usual.copy(rigs = app.settings.rigs, spread = WindowSpread.Three), () => { told = halfHeight(app, game); true })
    }
    assert(Math.abs(told - Math.tan(0.3)) > 0.03)
    fly { (app, game) =>
      Vector(() => app.monitors.isOverThree, () => app.look(Pga3dMotor.id).groups.size == 3, () => { assert(Math.abs(halfHeight(app, game) - told) < 1e-9); true })
    }
  }

  private final class Seen(val seconds: Double, val flown: Double, val plane: Pga3dMotor, val eye: Pga3dPoint, val look: Pga3dVector, val light: Seq[Radiance])

  private object Seen {
    def apply(app: ProstorApp, game: IslandsGame): Seen = {
      val plane = game.race.flight.pose
      val eye = game.camera.pose(plane.origin)
      val light = for (x <- 5 until 160 by 10; y <- 5 until 90 by 10) yield app.pixel(x, y).radiance
      new Seen(game.race.seconds, (plane.origin - new Race(game.ground).flight.position).norm, plane, eye.origin, game.camera.look, light)
    }
  }
}
