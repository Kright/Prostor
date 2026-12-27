package me.kright.prostor.engine

import org.scalatest.funsuite.AnyFunSuite

class HeadlessRunSuite extends AnyFunSuite {
  test("a command line without options is a run with a window, one with them a run of so many frames") {
    assert(HeadlessRun.of(Seq.empty) == null)
    val run = HeadlessRun.of(Seq("--png", "target/pictures", "--headless", "20", "--dt", "0.005", "--pixel", "1,2", "--pixel", "3,4", "--explain", "car.glb", "--explain", "car/wheel_fl", "--report")).nn
    assert(run.frames == 20 && run.dt == 0.005)
    assert(HeadlessRun.of(Seq("--headless", "3")).nn.dt == 1.0 / 60)
  }

  test("an option that is wrong is told with those there are") {
    for ((options, what) <- Seq(
      Seq("--headless", "ten") -> "--headless ten;",
      Seq("--headless") -> "--headless has no value;",
      Seq("--png", "here") -> "--png without --headless;",
      Seq("--headless", "3", "--pixel", "3") -> "--pixel 3;",
      Seq("--headless", "3", "--fast", "yes") -> "--fast is unknown;")) {
      val message = intercept[IllegalArgumentException](HeadlessRun.of(options)).getMessage.nn
      assert(message.startsWith(what) && message.contains("--headless <frames>"), message)
    }
    intercept[IllegalArgumentException](HeadlessRun.of(Seq("--headless", "0")))
  }

  test("options of the program are given back in their order, wherever they stand, and the run gets its script") {
    var pressed = 0L
    val (run, own) = HeadlessRun.split(Seq("23", "--headless", "3", "--auto", "--png", "here.png", "rays"), script = (frame, _) => pressed = frame)
    assert(run.nn.frames == 3 && own == Seq("23", "--auto", "rays"))
    run.nn.beforeFrame(2, new FrameInput)
    assert(pressed == 2)

    val (window, all) = HeadlessRun.split(Seq("23", "rays"))
    assert(window == null && all == Seq("23", "rays"))
  }

  test("pictures of frames go one after another by their names") {
    assert(HeadlessRun.pictureName(7) == "frame-0007.png" && HeadlessRun.pictureName(12345, window = 2) == "frame-12345-2.png")
  }
}
