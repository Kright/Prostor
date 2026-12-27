package me.kright.prostor.examples

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{ClearNoon, Displays}
import me.kright.prostor.glfw.{Glfw, GlfwWindow}
import me.kright.prostor.inspector.FrameTimes
import me.kright.prostor.tone.{DisplayCanvas, PlainTone}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import org.lwjgl.glfw.GLFW.glfwWindowShouldClose

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The program of [[spheres]] without `ProstorApp`: to be copied and changed. */
@main def spheresByHand(): Unit = {
  Using.resource(new Glfw) { glfw =>
    Using.resource(new GlfwWindow(glfw, "Spheres", 1280, 720))(playSpheresByHand)
  }
}

def playSpheresByHand(window: GlfwWindow): Unit = Using.resource(new CloseableScope) { scope =>
  val instance = scope(new VulkanInstance("Spheres", VulkanValidation.Off, window.glfw.surfaceExtensions))
  given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(Set(VulkanFeature.Swapchain))))
  val surface = scope(new VulkanWindowSurface("Spheres", window))
  val glsl = scope(new ShadercCompiler)
  val frames = scope(new VulkanFrames)
  val tone = scope(new PlainTone(glsl))
  val canvas = scope(DisplayCanvas("main", tone, window.width, window.height))
  val panels = scope(new WindowPanels(glsl, window))
  val times = new FrameTimes(frames.history)
  val windows = ArraySeq(window)
  val input = new FrameInput
  val clock = new FrameClock

  val environment = ClearNoon()
  val pass = scope(new SpherePass(glsl, environment))
  val camera = new FlyingCamera(Pga3dPoint(0, 2, -8))
  val ball = new BouncingBall(startHeight = 3)
  val physics = new FixedStep(1.0 / 240)

  while (!glfwWindowShouldClose(window.handle)) {
    frames.await()
    val isSeen = !window.isMinimized && surface.acquire()
    window.glfw.poll()
    clock.tick()
    canvas.resize(window.width, window.height)
    panels.begin(window.width, window.height, clock.dt)
    input.read(windows, panels)

    camera.fly(input, clock.dt)
    physics.advance(clock.dt)(ball.step(physics.step))
    if (ImGui.begin("Times")) times.draw()
    ImGui.end()
    panels.end()

    val viewpoint = Displays.single(fovY = 1.0, canvas.areas(0).aspect).viewpoint(camera.pose, canvas.areas)
    frames.frame { list =>
      if (isSeen) {
        canvas.begin(list)
        pass.draw(list, viewpoint, canvas.picture, ball.spheres(physics.share))
        canvas.finish(list, viewpoint)
        panels.draw(list, canvas.shown(0))
        list.show(canvas.shown(0).whole, surface)
      }
    }
    if (!isSeen) Thread.sleep(16)
  }
}
