package me.kright.prostor.glfw

import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.{BeforeAndAfterAll, Canceled, Failed, Outcome}

import scala.util.{Failure, Success, Try}

/** tests of windows without Vulkan; without a desktop they are cancelled */
abstract class GlfwSuite extends AnyFunSuite with BeforeAndAfterAll {
  private lazy val started: Try[Glfw] = Try(new Glfw)

  protected def glfw: Glfw = started.get

  protected def withWindow(body: GlfwWindow => Unit): Unit = {
    GlfwTestWindow.hint(isVisible = false)
    val window = new GlfwWindow(glfw, "a test of Prostor", 80, 60)
    try body(window) finally window.close()
  }

  override protected def withFixture(test: NoArgTest): Outcome = started match {
    case Success(_) => super.withFixture(test)
    case Failure(why: GlfwException) => Canceled(why)
    case Failure(why) => Failed(why)
  }

  override def afterAll(): Unit = {
    try super.afterAll() finally started.foreach(_.close())
  }
}
