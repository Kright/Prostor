package me.kright.prostor.examples.landscape

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.islands.CameraSticks
import me.kright.prostor.examples.sounds.Gamepad
import me.kright.prostor.nature.*
import me.kright.prostor.sky.*
import org.lwjgl.glfw.GLFW.{GLFW_KEY_B, GLFW_KEY_G, GLFW_KEY_L, GLFW_KEY_T}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** An island to fly over, with woods, stones and a road that goes over an arm of the sea by a bridge, with lanterns that burn at night. Keys and the mouse as in all examples, or a gamepad: the left stick flies, the right one turns, the right trigger is faster.
 *
 * L is for headlamps at the eye, G for grass of blades, of cards and none; it lies where you stand. T is for trees or none, B for the next place to see the bridge from.
 *
 * Own options: `view=whole`, `seat`, `end`, `below`, `bend` or `far` for one of those places, `at=<x>,<z>,<metres over the ground>`, `look=<yaw>,<pitch>` in degrees, `hour=10`, `go=100` to fly on by itself, metres a second,
 * `lamps`, `grass=cards` or `none`, `density=0.5`, `end=45`, `trees=none`, `water=none`, `mirror=0` for a sea that mirrors the sky alone, `size=2560x1440`, `plain` for a weak card, and with it `scale=0.85`. */
@main def landscape(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val words = own.map(_.split("=", 2)).map(word => word(0) -> word.lift(1).getOrElse("")).toMap
  val isPlain = words.contains("plain")
  val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = words.getOrElse("hour", "10").toDouble), Planet.earth.hazy(45_000, scaleHeight = 700), Clouds(cover = 0.25), if (isPlain) CloudsDetail.light else CloudsDetail())
  val size = words.getOrElse("size", "1280x720").split('x').map(_.toInt)
  val usual = if (isPlain) NatureLook.plain else NatureLook()
  val grass = usual.grass.copy(isCards = words.get("grass").contains("cards"), density = words.get("density").fold(usual.grass.density)(_.toDouble), end = words.get("end").fold(usual.grass.end)(_.toDouble))
  Using.resource(new ProstorApp("Landscape", size(0), size(1), run, environment = sky, types = Nature.types, startWith = _.nearest(if (isPlain) AppQuality.Light.of(AppSettings()).copy(scale = words.getOrElse("scale", "1").toDouble) else AppSettings()))) { app =>
    val at = words.getOrElse("at", "0,0,0").split(',').map(_.toDouble)
    val look = words.getOrElse("look", "0,-6").split(',').map(angle => Math.toRadians(angle.toDouble))
    val camera = new FlyingCamera(Pga3dPoint(at(0), Island.land.surface(at(0), at(1)) + at(2), at(1)), yaw = look(0), pitch = look(1), speed = 20)
    if (!words.contains("at")) viewOf(words.getOrElse("view", "whole")).stand(camera, Island.land.bridges(0))
    val nature = usual.copy(grass = if (words.get("grass").contains("none")) GrassLook.none else grass, woods = if (words.get("trees").contains("none")) WoodsLook.none else WoodsLook(),
      water = if (words.get("water").contains("none")) WaterLook.none else usual.water.copy(mirror = words.get("mirror").fold(usual.water.mirror)(_.toDouble)))
    playLandscape(app, sky, camera, speed = words.getOrElse("go", "0").toDouble, nature, areLampsOn = words.contains("lamps"))
  }
}

/** @param speed metres a second at which the camera flies on by itself, as high over the ground as it began */
def playLandscape(app: ProstorApp, sky: EarthSky, camera: FlyingCamera, speed: Double = 0, look: NatureLook = NatureLook(), areLampsOn: Boolean = false): Unit = {
  val land = Island.land
  val up = camera.position.y - land.surface(camera.position.x, camera.position.z)
  val eye = new AppEye(app)
  val nature = new Nature(app, land, look)
  val roadside = new Roadside(app, land.bridges(0))
  var nextView = BridgeView.Seat
  val headlamps = new Headlamps(app, areLampsOn)
  val foot = FlatArray.from(ArraySeq(camera.position))
  val pad = new Gamepad
  val sticks = new CameraSticks(pad)

  while (app.nextFrame()) {
    eye.follow()
    sky.advance(app.dt)
    camera.fly(app.input, app.dt)
    pad.read(app.input)
    sticks.move(camera, app.dt)
    if (speed > 0) {
      val to = camera.position + camera.pose.axisZ * (speed * app.dt)
      camera.position = Pga3dPoint(to.x, land.surface(to.x, to.z) + up, to.z)
    }
    if (app.input.wasPressed(GLFW_KEY_B)) {
      nextView.stand(camera, land.bridges(0))
      nextView = BridgeView.fromOrdinal((nextView.ordinal + 1) % BridgeView.values.length)
    }
    // out of the trunks, the rails and piers, and the ground or the bridge
    val place = land.push(nature.woods.push(camera.position, radius = 0.5), radius = 0.5)
    camera.position = place.copy(y = Math.max(place.y, Math.max(land.floor(place.x, place.y, place.z), land.water) + 0.3))
    val view = app.look(camera.pose)
    if (app.input.wasPressed(GLFW_KEY_G)) nature.grass.look = nextOf(nature.grass.look)
    if (app.input.wasPressed(GLFW_KEY_T)) nature.woods.look = if (nature.woods.look == WoodsLook.none) WoodsLook() else WoodsLook.none
    foot(0) = Pga3dPoint(place.x, land.height(place.x, place.z), place.z)
    nature.grass.press(foot, radius = 0.5)
    nature.follow(view)
    if (app.input.wasPressed(GLFW_KEY_L)) headlamps.areOn = !headlamps.areOn
    headlamps.follow(camera)
    roadside.follow(isNight = sky.heavens.sun.y < 0.05)
    app.draw(view)
  }
}

private def viewOf(word: String): BridgeView =
  BridgeView.values.find(_.toString.equalsIgnoreCase(word)).getOrElse(throw new IllegalArgumentException(s"view=$word: it is one of ${BridgeView.values.mkString(", ").toLowerCase}"))

private def nextOf(look: GrassLook): GrassLook =
  if (look == GrassLook.none) GrassLook() else if (look.isCards) GrassLook.none else GrassLook(isCards = true)
