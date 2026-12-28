package me.kright.prostor.examples.islands

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.examples.sounds.{DemoSound, Gamepad, KeyList, WavRun}
import me.kright.prostor.view.{LineColor, Viewpoint}
import me.kright.prostor.light.LightGlsl
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.Water
import me.kright.prostor.raytracing.RaySettings
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.sky.{Clouds, EarthSky, HighClouds, Planet, SkyClock}
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.sound.SoundWorld
import me.kright.prostor.stars.{BrightStars, MoonFace}
import me.kright.prostor.text.TextAlign
import org.lwjgl.glfw.GLFW.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What the engine can do, seen from a plane over an archipelago, as the night comes: it flies after the mouse or by the keys, which the list on the screen tells, and Tab opens a menu
 * of all there is. A race through ten rings is there for who likes it; it flies by itself through them with `demo`:
 * `demo --headless 3600 --png target/islands --every 600` shows a minute of it. `village` begins over a village at night, the time stands and the camera is free, by the keys or a gamepad;
 * `runway` on a strip, ready to take off, `landing` in the air before it: with `demo` it does by itself what is to be done there. `--wav flight.wav` writes what is heard of some flights into a file: [[ScriptedFlight]], [[WavRun]]. */
@main def islands(options: String*): Unit = {
  val wav = WavRun.of(options)
  if (wav != null) {
    require(wav.words.isEmpty, s"beside --wav <file> there is headphones, not ${wav.words.mkString(" ")}")
    wav.write(new ScriptedFlight(new Archipelago).record(_))
    return
  }

  val (run, own) = HeadlessRun.split(options)
  var file: SettingsFile | Null = null
  val sky = IslandsGame.sky()
  val smoke = IslandsGame.smoke(sky)
  Using.resource(new ProstorApp("The islands of Prostor", 1600, 900, run, panels = true, inspector = true, environment = smoke,
    hasRays = true, types = IslandsGame.types, startWith = { limits =>
      val usual = limits.withRaysIfDiscrete(IslandsGame.settings)
      // a run for pictures is the same on every desk
      if (run == null) file = new SettingsFile(new UserFolders("prostor").config.resolve("islands.txt"), usual)
      limits.nearest(if (file == null) usual else file.nn.saved)
    })) { app =>
    val ground = app.work("the islands") { _ =>
      if (run == null) Knocks.prepare()
      new Archipelago
    }
    val loading = new LoadingPanel(app)
    while (ground.result == null && app.nextFrame()) {
      loading.draw(isAlone = true)
      app.draw(app.look(Pga3dMotor.id))
    }
    val made = ground.result
    if (made != null) {
      val sound = if (run == null) DemoSound.open(app, "islands-sound.txt", new SoundWorld) else null
      val game = new IslandsGame(app, sky, smoke, made, isDemo = own.contains("demo"), file, sound)
      if (own.contains("village")) game.standOverVillage()
      else if (own.contains("runway")) game.go(Sight.TakeOff)
      else if (own.contains("landing")) game.go(Sight.Final)
      game.play()
    }
  }
}

/** @param file  where the numbers of the desk are kept for the next flight; null for nowhere
 * @param sound null for a silent flight */
final class IslandsGame(app: ProstorApp, sky: EarthSky, smoke: Smoke, val ground: Archipelago, isDemo: Boolean, file: SettingsFile | Null = null,
                        val sound: DemoSound | Null = null) {
  val race = new Race(ground)
  val hands = new Hands
  private val pad = new Gamepad
  val camera = new PlaneCamera(app, ground, pad)
  val time = new WorldTime
  private val world = new IslandsWorld(app, sky, ground, race)
  val trail = new PlaneTrail(smoke, ground, isWeak = !app.device.physical.discrete)
  val keys = new KeyList(app)
  private val clock = sky.clock.nn
  /** whether the eye gets used to a night */
  var opensEye = true
  /** where the menu has gone to last; null for the race as it began */
  var sight: Sight | Null = null
  val comparisons = new Comparisons(app, this, sky)
  private val menu = new DemoMenu(app, this, sky, pad)
  private val heard = if (sound == null) null else new PlaneSound(sound.world, ground)
  val eye = new AppEye(app)
  private val pace = new AppPace(app)
  val congratulation = new Congratulation(app, race)
  private val loading = new LoadingPanel(app)
  private val physics = new FixedStep(1.0 / 120, longest = 1)
  /** flies a demo that has begun on the airfield; null for the race */
  private var fieldPilot: FieldPilot | Null = null
  private val body = new SteppedPose(race.flight.pose)
  private val desk = if (file == null) null else new KeptDesk(app, file)
  camera.look = race.firstLook
  keys.isShown = !isDemo

  def play(shown: () => Unit = () => ()): Unit = while (app.nextFrame()) {
    eye.follow()
    readInput()
    // the time of the world begins when it is there
    time.advance(if (app.loading.isGoingOn) 0 else app.dt)
    physics.advance(time.dt) {
      race.step(if (isDemo) stickOfDemo() else hands.stick(race.flight), physics.step)
      body.step(race.flight.pose)
    }
    loading.draw(isAlone = true)

    comparisons.measure()
    val pose = body.at(physics.share)
    world.show(pose, time)
    trail.show(pose, race.flight.velocity.norm, time.dt)
    openEye()
    val eyes = camera.pose(plane = pose.origin)
    if (heard != null) heard.follow(race, pose, eyes, rides = !camera.isFree, time.realDt)
    val viewpoint = app.look(eyes, camera.fovY, camera.zoom)
    tell(viewpoint)
    world.follow(viewpoint)
    app.draw(viewpoint)
    shown()
  }

  private def stickOfDemo(): Stick = if (fieldPilot != null) fieldPilot.nn.stick(race.flight) else Pilot.stick(race.flight, race.wayAhead, throttle = 0.9)

  private def readInput(): Unit = {
    pad.read(app.input)
    menu.draw()
    if (desk != null) desk.keep()
    val input = app.input
    if (input.wasPressed(GLFW_KEY_P) || input.wasPressed(GLFW_KEY_PAUSE) || input.wasPressed(GLFW_KEY_0)) time.isPaused = !time.isPaused
    if (input.wasPressed(GLFW_KEY_MINUS)) time.slower()
    if (input.wasPressed(GLFW_KEY_EQUAL)) time.faster()
    if (input.wasPressed(GLFW_KEY_C)) camera.switch()
    if (input.wasPressed(GLFW_KEY_R)) if (sight != null && sight.nn.isOnField) go(sight.nn) else beginAnew()
    if (input.wasPressed(GLFW_KEY_L)) world.areLampsOn = !world.areLampsOn
    if (input.wasPressed(GLFW_KEY_T)) trail.isOn = !trail.isOn
    val hours = app.dt * Math.clamp(input.axis(GLFW_KEY_RIGHT_BRACKET, GLFW_KEY_LEFT_BRACKET) + (if (menu.isOpen) 0 else camera.hours), -1.0, 1.0)
    if (hours != 0) {
      clock.solarHour += hours
      clock.isByHand = true
    }

    camera.turn()
    if (camera.isFree) hands.letGo()
    else if (isDemo) camera.look += ((if (fieldPilot != null) fieldPilot.nn.look else race.wayAhead) - camera.look) * (1 - Math.exp(-2 * time.dt))
    else hands.read(input, camera.look, app.dt)
  }

  def areLampsOn: Boolean = world.areLampsOn

  def areLampsOn_=(areOn: Boolean): Unit = world.areLampsOn = areOn

  def skin: PlaneSkin = world.skin

  def skin_=(skin: PlaneSkin): Unit = world.skin = skin

  /** another hour and another place; the race goes on from there */
  def go(sight: Sight): Unit = {
    clock.solarHour = sight.solarHour
    clock.dayOfYear = sight.dayOfYear
    clock.moonPhase = sight.moonPhase
    clock.isByHand = true
    sky.clouds = IslandsGame.clouds.copy(cover = sight.cover, high = IslandsGame.clouds.high.copy(cover = sight.high))
    world.areLampsOn = sight.areLampsOn
    if (sight.looksAside) {
      // the plane is not to follow the eyes
      hands.steering = Steering.ByKeys
      camera.standAt(PlaneCamera.nearest)
    } else if (this.sight != null && this.sight.nn.looksAside) {
      hands.steering = Steering.ByMouse
      camera.standAt(PlaneCamera.usual)
    }
    this.sight = sight
    camera.lift = if (sight.isOnField) PlaneCamera.liftOfLanding else PlaneCamera.usualLift
    hands.throttle = sight.throttle
    fieldPilot = if (sight.isOnField) new FieldPilot(Archipelago.runway, isOnFinal = sight == Sight.Final) else null
    if (sight == Sight.TakeOff) race.stand(Archipelago.runway) else race.fly(Placement.looking(sight.place, sight.place + sight.look), sight.speed)
    jump(if (sight.view == null) sight.look else sight.view)
  }

  /** at night, over its street, the time stands and the camera is free */
  def standOverVillage(): Unit = {
    go(Sight.Dusk)
    clock.solarHour = 20.5
    time.isPaused = true
    keys.isShown = false
    val village = Archipelago.villages.head
    def over(along: Double, aside: Double, height: Double): Pga3dPoint = {
      val x = village.x - Math.sin(village.yaw) * along - Math.cos(village.yaw) * aside
      val z = village.z + Math.cos(village.yaw) * along - Math.sin(village.yaw) * aside
      Pga3dPoint(x, ground.surface(x, z) + height, z)
    }
    camera.leaveTo(over(-125, 20, 22), over(0, 0, 3))
  }

  def giveBackEvening(): Unit = {
    val ofRace = IslandsGame.clock()
    clock.solarHour = ofRace.solarHour + race.seconds * ofRace.pace / 3600
    clock.dayOfYear = ofRace.dayOfYear
    clock.moonPhase = ofRace.moonPhase
    clock.latitude = ofRace.latitude
    clock.pace = ofRace.pace
    clock.isByHand = false
    sky.clouds = IslandsGame.clouds
    sight = null
    comparisons.forget()
    eye.jump()
  }

  private def jump(look: Pga3dVector): Unit = {
    body.jump(race.flight.pose)
    trail.forget()
    if (camera.isFree) camera.switch()
    camera.look = look
    comparisons.forget()
    eye.jump()
  }

  /** The eye gets used to a night with the sun far under the horizon, and not in the dusk, whose lamps would burn. */
  private def openEye(): Unit = {
    val night = if (opensEye) MathUtil.smoothStep(-0.05, -0.21, sky.heavens.sun.y) else 0
    eye.leastShare = 1.0 / (1 << Math.round(14 * night).toInt)
  }

  def beginAnew(): Unit = {
    race.beginAnew()
    hands.throttle = Hands.usualThrottle
    fieldPilot = null
    camera.lift = PlaneCamera.usualLift
    if (sight != null && sight.nn.isOnField) sight = null
    if (!clock.isByHand) clock.solarHour = IslandsGame.startHour
    time.isPaused = false
    jump(race.firstLook)
  }

  private def tell(viewpoint: Viewpoint): Unit = {
    pace.draw()
    app.text.line("kright.me/en/prostor", x = 0.98, y = 0.03, size = 0.024, align = TextAlign.Right)
    app.text.line(f"${race.flight.position.y}%.0f m", x = 0.02, y = 0.93, size = 0.05, align = TextAlign.Left)
    app.text.line(f"${race.flight.velocity.norm * 3.6}%.0f km/h", x = 0.98, y = 0.93, size = 0.05, align = TextAlign.Right)

    tellKeys()
    if (race.isCrashed) app.text.line("You have crashed.  R to begin anew", y = 0.25, size = 0.05, color = LineColor(1, 0.45, 0.3))
    tellField()
    if (!race.isWon && (sight == null || !menu.isOpen && !(sight.nn.isOnField && isAtField))) tellRace(viewpoint)
    congratulation.draw()
  }

  /** who has come here to land has no eyes for rings */
  private def isAtField: Boolean = race.flight.isOnWheels || sight != null && sight.nn == Sight.Final

  private def throttle: Double = if (isDemo) race.flight.stick.throttle else hands.throttle

  private def tellField(): Unit = if (!race.isCrashed && !camera.isFree) {
    val words = FieldWords.of(race.flight, Archipelago.runway, throttle, isByMouse = hands.steering == Steering.ByMouse)
    if (words != null) app.text.line(words, y = 0.2, size = 0.035, color = KeyList.gold)
  }

  private def tellRace(viewpoint: Viewpoint): Unit = {
    val gold = LineColor(1, 0.80, 0.42)
    app.text.line(s"rings ${race.passed} of ${race.rings.size}   ${race.clock}", x = 0.98, y = 0.075, size = 0.035, color = gold, align = TextAlign.Right)
    if (race.isOutOfTurn) app.text.line("The next ring is the bright one", y = 0.25, size = 0.05, color = gold)
    for (ring <- race.next) {
      val metres = f"${(ring.center - race.flight.position).norm}%.0f m"
      val middle = app.onDisplay(viewpoint, ring.center)
      if (middle != null && middle.isShown) {
        val over = app.onDisplay(viewpoint, ring.center + Pga3dVector(0, Ring.radius + 4, 0))
        if (over != null) app.text.line(metres, over.x, over.y, size = 0.03, color = gold, display = over.display)
      } else {
        val display = viewpoint.groups.size / 2
        val edge = EdgeMark.towards(ring.center, viewpoint.groups(display).cameras(0))
        app.text.line(if (edge.arrow == "→") s"$metres →" else s"${edge.arrow} $metres", edge.x, edge.y, size = 0.045, color = gold, align = edge.align, display = display)
      }
    }
  }

  /** how it is flown and at what pace, and the keys */
  private def tellKeys(): Unit = {
    val way = hands.steering match {
      case _ if isDemo => "it flies by itself"
      case _ if camera.isFree => "free camera"
      case Steering.ByMouse => "after the mouse"
      case Steering.ByKeys => "by the keys"
    }
    val pace = if (time.isPaused) "   pause" else if (time.pace != 1) s"   time ×${time.pace}" else ""
    val minutes = (clock.solarHour * 60).toInt
    app.text.line(f"$way%s   throttle ${throttle * 100}%.0f %%   ${minutes / 60 % 24}%02d:${minutes % 60}%02d$pace%s", y = 0.93, size = 0.035)
    keys.draw(if (sound != null) FlightKeys.firstWithSound else FlightKeys.first, FlightKeys.of(camera.isFree, isDemo, hands.steering, hasThree = app.monitors.refusal == null))
    if (!app.input.needsPointer && !camera.hasMouse) {
      app.text.line(s"click in the window: ${if (!camera.isFree && !isDemo && hands.steering == Steering.ByMouse) "steer" else "look around"} by the mouse again", y = 0.86, size = 0.035, color = KeyList.gold)
    }
  }
}


object IslandsGame {
  val types: ArraySeq[MaterialType[?]] = ArraySeq(GroundMaterial.ground) ++ Water.types

  /** The lamps of the villages glow in the dusk and do not burn, the clouds one flies among are white by day.
   * Without `vsync` the corner of the picture tells how many frames the card can draw. */
  val settings: AppSettings = AppSettings(vsync = false, eye = EyeSettings(leastNits = 6, dayRise = 0.6), rays = RaySettings(metres = 4000))

  /** by the sun, which sets at 18 */
  val startHour = 17.3

  /** in September: the sun goes down behind the western islands while the race is flown, the moon is up in the south-east */
  def clock(): SkyClock = new SkyClock(latitude = 0.66, dayOfYear = 258, startHour, pace = 36, moonPhase = 0.36)

  /** m, by the sea */
  val visibility = 32_000.0

  def air(visibility: Double): Planet = Planet.earth.hazy(visibility, scaleHeight = 900)

  val clouds: Clouds = Clouds(cover = 0.38, base = 1100, thickness = 700, wind = Pga3dVector(7, 0, 3), seed = 4, high = HighClouds(cover = 0.45))

  def sky(): EarthSky = new EarthSky(clock(), air(visibility), clouds, stars = BrightStars.load(), moonMap = MoonFace.load())

  /** the air of the game: that sky with the trail of the plane in it, on which lamps shine */
  def smoke(sky: EarthSky): Smoke = new Smoke(sky, LightGlsl.airLight)
}
