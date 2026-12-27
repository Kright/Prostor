package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{AppEye, HeadlessRun, ProstorApp}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.light.{LightGlsl, VideoFile}
import me.kright.prostor.smoke.Smoke
import me.kright.prostor.vulkan.*

import java.lang.foreign.{MemorySegment, ValueLayout}
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** [[LitStreet]]: ten seconds of video from behind the car that is driven and from its seat, and pictures. The first argument is a part of the name of
 * a device, the second a folder; a third one, `smoke`, has tyres burn on the road. */
object NightStreet {
  private val (width, height, frames) = (1280, 720, 600)

  def main(args: Array[String]): Unit = {
    val folder = Path.of(args(1))
    Files.createDirectories(folder)
    for (isInside <- ArraySeq(false, true)) {
      val sky = Vienna.sky(hour = 23.7)
      Using.resource(new ProstorApp("Night street", width, height, new HeadlessRun(frames), environment = if (args.contains("smoke")) new Smoke(sky, LightGlsl.airLight) else sky,
        card = instance => instance.devices.find(_.name.contains(args(0))).get))(film(_, folder, if (isInside) "seat" else "outside", isInside))
    }
  }

  private def film(app: ProstorApp, folder: Path, name: String, isInside: Boolean): Unit = {
    import app.given
    val street = new LitStreet(app)
    val eye = new AppEye(app)
    val readback = app.scope(new VulkanReadback("street/pixels", app.canvas.shown(0).whole.bytes))
    Using.resource(new VideoFile(folder.resolve(s"$name.mp4"), width, height, VideoFile.small*)) { video =>
      while (app.nextFrame()) {
        eye.follow()
        for (_ <- 0 until 4) street.step(app.input, 1.0 / 240)
        street.show()
        app.draw(if (isInside) app.look(seat(street.seat), fovY = 1.3) else app.look(behind(street.car), fovY = 0.9))
        app.device.queue.run("street")(_.read(app.canvas.shown(0).whole, readback))
        val pixels = readback.await().toArray(ValueLayout.JAVA_BYTE)
        video.add(pixels)
        if (app.frameNumber % 187 == 60) VulkanPng.save(width, height, MemorySegment.ofArray(pixels), folder.resolve(s"$name-${app.frameNumber}.png"))
      }
    }
  }

  private def behind(car: Pga3dMotor): Pga3dMotor = {
    val eye = car.origin - car.axisZ * 5.5 - car.axisX * 2.4 + Pga3dVector(0, 1.7, 0)
    looking(eye, to = car.origin + car.axisZ * 3 + Pga3dVector(0, 0.9, 0))
  }

  private def seat(eyes: Pga3dMotor): Pga3dMotor = looking(eyes.origin, to = eyes.origin + eyes.axisZ - eyes.axisX * 0.2 - Pga3dVector(0, 0.05, 0))

  private def looking(eye: Pga3dPoint, to: Pga3dPoint): Pga3dMotor = {
    val camera = new FlyingCamera(eye)
    camera.lookAt(to)
    camera.pose
  }
}
