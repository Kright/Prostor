package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{HeadlessRun, ProstorApp}
import me.kright.prostor.nature.ground.WindowReaches
import me.kright.prostor.view.Viewpoint

import java.lang.management.ManagementFactory
import java.nio.file.{Files, Path}
import java.util.concurrent.locks.LockSupport
import scala.util.Using

/** What a flight over mountains with grass costs the loop, in real time at 60 frames a second, and how often the ground is coarser than it should be: metres a second, metres up, seconds, with woods and stones or without, seen by rays or not. Other
 * programs take the core away for milliseconds, so beside what the clock says stand the time that the thread has worked, the time it was ready and had no core, by Linux, and what is left:
 * a lock or a pause of ours. */
@main def flightBenchmark(speed: Double, up: Double, seconds: Double, isWooded: Boolean, isSeenByRays: Boolean): Unit = {
  val dt = 1.0 / 60
  val frames = (seconds / dt).toInt
  val warm = 180
  val land = Land(Lands.island(half = 5000, high = 550, seed = 1), water = 0).withRoads(Road.dirt(Array(Pga3dPoint(-3000, 0, 0), Pga3dPoint(0, 0, 300), Pga3dPoint(3000, 0, 0))))
  Using.resource(new ProstorApp("flight", 1280, 720, new HeadlessRun(Int.MaxValue, dt, loadsAtOnce = false), types = Ground.types ++ Grass.types ++ Woods.types ++ Stones.types, hasRays = true)) { app =>
    val ground = new Ground(app, land, GroundLook(isSeenByRays = isSeenByRays))
    val grass = new Grass(app, ground.windows, new Wind(app))
    val (woods, stones) = (new Woods(app, land, if (isWooded) WoodsLook() else WoodsLook.none, ground = ground.windows), new Stones(app, land, if (isWooded) StonesLook() else StonesLook.none, ground = ground.windows))
    val began = System.nanoTime()

    def follow(view: Viewpoint): Unit = {
      ground.follow(view)
      woods.follow(view)
      stones.follow(view)
    }

    def sinceBegin: Double = (System.nanoTime() - began) / 1e6

    var groundAt = 0.0
    while (!(ground.isReady && woods.isReady && stones.isReady) && app.nextFrame()) {
      val view = app.look(Pga3dMotor.id)
      follow(view)
      app.draw(view)
      if (ground.isReady && groundAt == 0) groundAt = sinceBegin
    }
    println(f"at the start: the ground ready after $groundAt%.0f ms, woods and stones after $sinceBegin%.0f, ${app.scene.objectsTaken} objects")

    val threads = ManagementFactory.getThreadMXBean.nn
    val took, worked, unserved, stood, ofGrass, drawn = new Array[Double](frames)
    val share = Array.fill(3)(new Array[Double](frames))
    val camera = new FlyingCamera(Pga3dPoint(-2500, 0, 0), yaw = 0.5 * Math.PI)
    var next = System.nanoTime()
    var frame = -warm
    while (frame < frames && app.nextFrame()) {
      next += (1e9 * dt).toLong
      val t = frame * dt
      val (x, z) = (-2500 + speed * Math.max(t, 0), 300 * Math.sin(speed * t / 700))
      camera.position = Pga3dPoint(x, land.surface(x, z) + up, z)
      val view = app.look(camera.pose)
      val unservedBefore = unservedNs()
      val workedBefore = threads.getCurrentThreadCpuTime
      val before = System.nanoTime()
      follow(view)
      if (frame >= 0) {
        took(frame) = (System.nanoTime() - before) / 1e6
        worked(frame) = (threads.getCurrentThreadCpuTime - workedBefore) / 1e6
        unserved(frame) = (unservedNs() - unservedBefore) / 1e6
        stood(frame) = Math.max(took(frame) - worked(frame) - unserved(frame), 0)
        for (level <- share.indices) share(level)(frame) = ground.windows.reach(level) / WindowReaches.nominal(level)
      }
      val beforeGrass = System.nanoTime()
      grass.follow(view)
      if (frame >= 0) ofGrass(frame) = (System.nanoTime() - beforeGrass) / 1e6
      val beforeDraw = threads.getCurrentThreadCpuTime
      app.draw(view)
      if (frame >= 0) drawn(frame) = (threads.getCurrentThreadCpuTime - beforeDraw) / 1e6
      while (System.nanoTime() < next) LockSupport.parkNanos(next - System.nanoTime())
      frame += 1
    }
    println(f"$speed%.0f m/s, $up%.0f m up, $frames frames")
    for ((name, times) <- Seq("by the clock" -> took, "work of the thread" -> worked, "without a core" -> unserved, "a lock or a pause" -> stood, "grass, by the clock" -> ofGrass, "work of `draw`" -> drawn)) {
      println(f"$name: mean ${times.sum / frames}%.3f ms, 99 of 100 within ${times.sorted.apply(frames * 99 / 100)}%.3f, worst ${times.max}%.3f, longer than 2 ms ${times.count(_ > 2)}")
    }
    println(worked.indices.sortBy(-worked(_)).take(5).map(frame => f"$frame: ${worked(frame)}%.2f").mkString("the most work, by frames: ", ", ", ""))
    println(share.indices.map(level => f"cells of ${WindowReaches.cellOf(level)}%.1f m: the reach is ${100 * share(level).sum / frames}%.0f %% of its own, at least ${100 * share(level).min}%.0f %%").mkString("\n"))
  }
}

/** how long this thread was ready to run and did not, since its start; 0 where there is no Linux */
private def unservedNs(): Long = {
  val file = Path.of("/proc/thread-self/schedstat").nn
  if (Files.exists(file)) Files.readString(file).trim.split(' ')(1).toLong else 0
}
