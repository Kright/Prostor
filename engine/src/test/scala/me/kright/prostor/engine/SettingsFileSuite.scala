package me.kright.prostor.engine

import me.kright.prostor.monitors.{MonitorCount, MonitorRig, WindowSpread}
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}

class SettingsFileSuite extends AnyFunSuite {
  private val usual = AppSettings(eye = EyeSettings(leastNits = 6, dayRise = 0.6))

  private def inFolder(body: Path => Unit): Unit = {
    val folder = Path.of("target", "settings-file").toAbsolutePath
    Files.createDirectories(folder)
    val own = Files.createTempDirectory(folder, "run")
    body(own.resolve("config").resolve("game.txt"))
  }

  private def lines(file: Path): Set[String] = Files.readString(file).linesIterator.toSet

  test("what a player has changed is there at the next start, and only that is in the file: the rest goes with the program") {
    inFolder { path =>
      val first = new SettingsFile(path, usual)
      assert(first.saved == usual && first.refusal == null && !Files.exists(path.getParent))
      first.save(usual)
      assert(!Files.exists(path))
      val told = usual.copy(rigs = Map("DP-0" -> MonitorRig(scaleOfThree = 0.7)), spread = WindowSpread.Three, eye = EyeSettings(leastNits = 6))
      first.save(told)
      assert(first.refusal == null && new SettingsFile(path, usual).saved == told)
      assert(lines(path).contains("spread = Three") && !lines(path).exists(_.contains("leastNits")))
      assert(new SettingsFile(path, usual.copy(eye = EyeSettings(leastNits = 2, dayRise = 0.6))).saved == told.copy(eye = EyeSettings(leastNits = 2)))
      first.save(usual)
      assert(new SettingsFile(path, usual).saved == usual)
      assert(Files.list(path.getParent).nn.count == 1)
    }
  }

  test("a file that is not understood is the usual settings and a word why; it is kept beside when another is written. One of another version is read") {
    inFolder { path =>
      Files.createDirectories(path.getParent)
      for (spoiled <- Seq("vsync = maybe".getBytes, "rays.perPixel = 1000".getBytes, Array[Byte](-1, -2, 0, 61, -61))) {
        Files.write(path, spoiled)
        val file = new SettingsFile(path, usual)
        assert(file.saved == usual && file.refusal.nn.contains("game.txt"))
        file.save(usual.copy(scale = 0.5))
        assert(file.refusal == null && lines(path) == Set("scale = 0.5"))
        assert(Files.readAllBytes(path.resolveSibling("game.txt.bad")).sameElements(spoiled))
      }
      Files.writeString(path, "wings = 2\nrig.1 = DP-0\nrig.1.count = Three\nrig.1.wings = 2\nno line")
      assert(new SettingsFile(path, usual).saved.rigs.keySet == Set("DP-0"))
    }
  }

  test("a file from before the eye was a group: its numbers of the eye are as usual, the rest is the player's") {
    inFolder { path =>
      Files.createDirectories(path.getParent)
      Files.writeString(path, "eyeAge = 70\nleastNits = 2\nglare = 1000\nhidesBands = true\nscale = 0.5\nrig.1 = DP-0\nrig.1.count = Three\n")
      val file = new SettingsFile(path, usual)
      assert(file.refusal == null && file.saved == usual.copy(hidesBands = true, scale = 0.5, rigs = Map("DP-0" -> MonitorRig(MonitorCount.Three))))
    }
  }

  test("a place where nothing can be written stops nobody") {
    inFolder { path =>
      Files.writeString(path.getParent, "a file where the folder would be")
      val file = new SettingsFile(path, usual)
      file.save(usual.copy(scale = 0.5))
      assert(file.saved.scale == 0.5 && file.refusal.nn.startsWith("the settings are not kept"))
    }
  }
}
