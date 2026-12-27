package me.kright.prostor.imgui

import imgui.{ImColor, ImDrawData, ImGui}
import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.nio.{ByteBuffer, ByteOrder}
import scala.collection.immutable.ArraySeq

class ImGuiPanelsSuite extends VulkanDeviceSuite {
  private val background = ImGuiTestScreen.background
  private val red = Seq(255, 0, 0, 255)

  deviceTest("a rectangle is where ImGui puts it, in its own colour, and half of one is mixed as the encoded numbers are") {
    withScreen(64, 48) { screen =>
      val seen = screen.settle(1) {
        ImGui.getForegroundDrawList.addRectFilled(10f, 20f, 30f, 25f, ImColor.rgba(200, 30, 90, 255))
        ImGui.getForegroundDrawList.addRectFilled(40f, 20f, 60f, 25f, ImColor.rgba(255, 0, 55, 102))
      }.draw()
      for ((x, y) <- seen.all) {
        val expected =
          if (y < 20 || y >= 25) background
          else if (x >= 10 && x < 30) Seq(200, 30, 90, 255)
          else if (x >= 40 && x < 60) Seq(133, 61, 114, 255)
          else background
        assert(isNear(seen.rgba(x, y), expected), s"at $x, $y")
      }
    }
  }

  deviceTest("what ImGui clips is not drawn, to a pixel, also when its rectangle is not whole") {
    withScreen(64, 48) { screen =>
      val seen = screen.settle(1) {
        val list = ImGui.getForegroundDrawList
        list.pushClipRect(10f, 12f, 20.3f, 21.8f)
        list.addRectFilled(0f, 0f, 64f, 48f, ImColor.rgba(255, 0, 0, 255))
        list.popClipRect()
      }.draw()
      for ((x, y) <- seen.all) {
        assert(seen.rgba(x, y) == (if (x >= 10 && x < 20 && y >= 12 && y < 22) red else background), s"at $x, $y")
      }
    }
  }

  deviceTest("the panels lie in the rectangle of the pass, and what the program draws after them in it is not clipped") {
    withScreen(64, 48) { screen =>
      screen.panels.frame(width = 32, height = 24, dt = 0.01) {
        ImGui.getForegroundDrawList.pushClipRect(4f, 4f, 8f, 8f)
        ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 32f, 24f, ImColor.rgba(255, 0, 0, 255))
        ImGui.getForegroundDrawList.popClipRect()
      }
      device.queue.run("test/rectangles") { list =>
        list.render(screen.cleared)(_ => ())
        list.render(screen.over, x = 32, y = 0, width = 32, height = 24)(render => screen.panels.draw(list, render))
        list.render(screen.over, x = 0, y = 24, width = 32, height = 24)(render => screen.panels.draw(list, render))
      }
      val seen = VulkanTestPixels.of(screen.picture.whole)
      for ((x, y) <- seen.all) {
        val isDrawn = (x >= 36 && x < 40 && y >= 4 && y < 8) || (x >= 4 && x < 8 && y >= 28 && y < 32)
        assert(seen.rgba(x, y) == (if (isDrawn) red else background), s"at $x, $y")
      }
    }
  }

  deviceTest("several lists, with different numbers of vertices and indices, lie one over another in their order") {
    withScreen(64, 48) { screen =>
      val seen = screen.settle(1) {
        ImGui.getForegroundDrawList.addRectFilled(20f, 0f, 30f, 48f, ImColor.rgba(255, 0, 0, 255))
        val under = ImGui.getBackgroundDrawList
        under.addCircleFilled(50f, 38f, 8f, ImColor.rgba(0, 0, 255, 255))
        for (x <- Seq(10f, 0f, 20f)) under.addRectFilled(x, 10f, x + 5f, 20f, ImColor.rgba(0, 255, 0, 255))
      }.draw()
      assert(seen.rgba(50, 38) == Seq(0, 0, 255, 255))
      for ((x, y) <- seen.all if x < 40 || y < 28) {
        val expected = if (x >= 20 && x < 30) red else if (y >= 10 && y < 20 && x < 15 && x % 10 < 5) Seq(0, 255, 0, 255) else background
        assert(seen.rgba(x, y) == expected, s"at $x, $y")
      }
    }
  }

  deviceTest("more than 65 535 vertices in one list are drawn, every one") {
    withScreen(256, 256) { screen =>
      val seen = screen.settle(1) {
        val list = ImGui.getForegroundDrawList
        for (i <- 0 until 20_000) {
          val (x, y) = ((i % 256).toFloat, (i / 256).toFloat)
          list.addRectFilled(x, y, x + 1f, y + 1f, colorOf(i))
        }
      }.draw()
      val lists = ImGui.getDrawData
      assert((0 until lists.getCmdListsCount).exists(i => (0 until lists.getCmdListCmdBufferSize(i)).exists(lists.getCmdListCmdBufferVtxOffset(i, _) > 0)))
      for ((x, y) <- seen.all) {
        val i = y * 256 + x
        assert(seen.rgba(x, y) == (if (i < 20_000) Seq(i & 0xff, i >> 8, 7, 255) else background), s"at $x, $y")
      }
    }
  }

  for (format <- Seq(VulkanFormat.Rgba8, VulkanFormat.Rgba8Srgb)) deviceTest(s"a picture of $format in a panel has the numbers it holds") {
    withScreen(300, 160) { screen =>
      withScope { scope =>
        val picture = scope(ImGuiTestPicture.gradient(format))
        val seen = screen.settle(1) {
          ImGui.getForegroundDrawList.addImage(ImGuiTexture.of(picture.whole), 10f, 20f, 266f, 148f)
        }.draw()
        for ((x, y) <- seen.all) {
          val isInside = x >= 10 && x < 266 && y >= 20 && y < 148
          assert(isNear(seen.rgba(x, y), if (isInside) ImGuiTestPicture.texel(x - 10, y - 20) else background), s"at $x, $y")
        }
      }
    }
  }

  for (format <- Seq(VulkanFormat.Bc2, VulkanFormat.Bc2Srgb)) deviceTest(s"a picture of $format has them too") {
    withScreen(32, 32) { screen =>
      withScope { scope =>
        val picture = scope(ImGuiTestPicture.packed(format))
        val seen = screen.settle(1)(ImGui.getForegroundDrawList.addImage(ImGuiTexture.of(picture.whole), 0f, 0f, 32f, 32f)).draw()
        assert(seen.rgba(16, 16).take(3).forall(channel => Math.abs(channel - ImGuiTestPicture.grey) <= 2), seen.rgba(16, 16))
      }
    }
  }

  deviceTest("a picture that is closed, and the one the panels are drawn into, are refused by name") {
    withScreen(64, 48) { screen =>
      val picture = ImGuiTestPicture.gradient(VulkanFormat.Rgba8)
      val id = ImGuiTexture.of(picture.whole)
      screen.frame(ImGui.getForegroundDrawList.addImage(id, 0f, 0f, 10f, 10f))
      picture.close()
      assert(intercept[IllegalStateException](screen.draw()).getMessage.nn.contains("ImGuiPush.picture is"))

      screen.frame(ImGui.getForegroundDrawList.addImage(ImGuiTexture.of(screen.picture.whole), 0f, 0f, 10f, 10f))
      assert(intercept[IllegalStateException](screen.draw()).getMessage.nn.contains("draws into test/screen"))
    }
  }

  deviceTest("a target whose colours are not encoded, or that cannot hold the signal, is refused") {
    withScope { scope =>
      for ((format, signal) <- Seq(VulkanFormat.Rgba16Float -> VulkanSignal.Srgb8, VulkanFormat.Rgba8Srgb -> VulkanSignal.Srgb8, VulkanFormat.Rgba8 -> VulkanSignal.Hdr10,
        VulkanFormat.Rgb10A2 -> VulkanSignal.ScRgb)) {
        val screen = scope(new ImGuiTestScreen(16, 16, format = format))
        screen.frame(ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 10f, 10f, ImColor.rgba(255, 255, 255, 255)))
        val message = intercept[IllegalArgumentException](device.queue.run("test/refused")(screen.record(_, signal))).getMessage.nn
        assert(message.contains(s"$format") && message.contains(s"as $signal") && message.contains("after its tone"))
      }
    }
  }

  deviceTest("on a display of HDR white of a panel is white paper, a grey is the share of it that it is on sRGB, black is black; on a dimmed one too") {
    withScope { scope =>
      // SMPTE ST 2084: 203, 43.8 and 0 cd/m2; 43.8 is the grey of 128
      val codes = Seq(0.5807, 0.4278, 0.0)
      for ((signal, paper, expected) <- Seq((VulkanSignal.Hdr10, 203.0, codes), (VulkanSignal.ScRgb, 160.0, Seq(2.0, 2 * SrgbCurve.toLinear(128 / 255.0), 0.0)),
        (VulkanSignal.Srgb10, 1.0, Seq(1.0, 128 / 255.0, 0.0)), (VulkanSignal.Srgb10, SrgbCurve.toLinear(0.5), Seq(0.5, 0.238, 0.0)))) {
        val screen = scope(new ImGuiTestScreen(48, 8, format = signal.format))
        screen.frame {
          for ((grey, i) <- Seq(255, 128, 0).zipWithIndex) {
            ImGui.getForegroundDrawList.addRectFilled(16f * i, 0f, 16f * i + 16, 8f, ImColor.rgba(grey, grey, grey, 255))
          }
        }
        device.queue.run("test/hdr")(screen.record(_, signal, paper))
        val texels = ByteBuffer.wrap(VulkanTestPictures.read(screen.picture.whole)).order(ByteOrder.LITTLE_ENDIAN)
        for ((code, i) <- expected.zipWithIndex; texel = 4 * 48 + 16 * i + 8) {
          val seen =
            if (signal == VulkanSignal.ScRgb) java.lang.Float.float16ToFloat(texels.getShort(texel * 8 + 2)).toDouble
            else (texels.getInt(texel * 4) >>> 10 & 1023) / 1023.0
          assert(Math.abs(seen - code) < 0.0015, s"$signal $paper, bar $i")
        }
      }
    }
  }

  deviceTest("into the format of a window the colours are the same") {
    withScope { scope =>
      val screen = scope(new ImGuiTestScreen(8, 8, format = VulkanFormat.Bgra8))
      val seen = screen.settle(1)(ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 8f, 8f, ImColor.rgba(200, 30, 90, 255))).draw()
      assert(seen.rgba(4, 4) == Seq(90, 30, 200, 255))
    }
  }

  deviceTest("letters are asked for as they are met, and moved into larger textures: all stay good") {
    withScreen(700, 60) { screen =>
      val text = "Щука ёж 0123 Ωμέγα"
      val line = (letters: String, size: Int) => ImGui.getForegroundDrawList.addText(ImGui.getFont, size, 4f, 4f, ImColor.rgba(255, 255, 255, 255), letters)
      val before = screen.settle(1)(line(text, 32)).draw()
      val images = letterImages(screen)
      for (size <- 20 to 90 by 5) screen.settle(1)(line((0x400 until 0x460).map(_.toChar).mkString, size)).draw()
      assert(letterImages(screen).map(_.label) != images.map(_.label))
      val after = screen.settle(1)(line(text, 32)).draw()
      assert(before.all.forall((x, y) => before.isSame(after, x, y)))
      assert(before.all.count((x, y) => before.rgba(x, y)(0) > 200) > 500)
    }
  }

  for (scale <- Seq(1.0, 1.5)) deviceTest(s"at scale $scale a texel of a letter is a pixel, in Russian too, and one missing in the font is another picture") {
    withScope { scope =>
      val screen = scope(new ImGuiTestScreen(400, 60, scale))
      screen.settle(1)(ImGui.getForegroundDrawList.addText(4f, 4f, ImColor.rgba(255, 255, 255, 255), "Жук и 漢"))
      val letters = letterImages(screen).head
      val corners = vertices(ImGui.getDrawData)
      assert(corners.length == 5 * 4)
      for (letter <- corners.grouped(4)) {
        val (first, last) = (letter(0), letter(2))
        assert(Math.abs((last.u - first.u) * letters.width - (last.x - first.x)) < 0.01)
        assert(Math.abs((last.v - first.v) * letters.height - (last.y - first.y)) < 0.01)
        assert(first.x == Math.rint(first.x) && first.y == Math.rint(first.y))
      }
      assert(corners.map(corner => (corner.u, corner.v)).distinct.length == 5 * 4)
    }
  }

  deviceTest("a panel that throws, or forgets its end, spoils neither its frame nor the next") {
    withScreen(300, 200) { screen =>
      val thrown = intercept[IllegalStateException](screen.frame {
        ImGui.begin("thrown")
        ImGui.beginChild("inner")
        throw new IllegalStateException("of the panel")
      })
      assert(thrown.getMessage == "of the panel")
      screen.frame { ImGui.begin("forgotten") }
      val seen = screen.settle(1)(ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 300f, 200f, ImColor.rgba(255, 0, 0, 255))).draw()
      assert(seen.rgba(150, 100) == red)
    }
  }

  deviceTest("two contexts: each has its size, its panels and its letters, and the frames of one between those of the other change nothing") {
    withScreen(64, 48) { first =>
      withScreen(32, 24) { second =>
        for (_ <- 0 until 3) {
          first.frame(ImGui.getForegroundDrawList.addRectFilled(0f, 0f, ImGui.getIO.getDisplaySizeX, 48f, ImColor.rgba(255, 0, 0, 255)))
          second.frame(ImGui.getForegroundDrawList.addRectFilled(0f, 0f, ImGui.getIO.getDisplaySizeX, 24f, ImColor.rgba(0, 0, 255, 255)))
        }
        val (one, other) = (first.draw(), second.draw())
        assert(one.all.forall((x, y) => one.rgba(x, y) == red) && other.all.forall((x, y) => other.rgba(x, y) == Seq(0, 0, 255, 255)))
      }
    }
  }

  deviceTest("without a panel nothing is drawn, before the first frame and in one of no size too") {
    withScreen(8, 8) { screen =>
      assert(screen.draw().rgba(4, 4) == background)
      assert(screen.settle(1)(()).draw().rgba(4, 4) == background)
      screen.panels.frame(width = 0, height = 0, dt = 0.0)(ImGui.getForegroundDrawList.addRectFilled(0f, 0f, 8f, 8f, ImColor.rgba(255, 0, 0, 255)))
      assert(screen.draw().rgba(4, 4) == background)
    }
  }

  private def withScreen(width: Int, height: Int)(body: ImGuiTestScreen => Unit)(using VulkanDevice): Unit =
    withScope(scope => body(scope(new ImGuiTestScreen(width, height))))

  private def letterImages(screen: ImGuiTestScreen): Seq[VulkanImageInfo] =
    screen.device.lifetimes.live.collect { case image: VulkanImage if image.label.startsWith("test/letters") => image.info }

  private def colorOf(i: Int): Int = ImColor.rgba(i & 0xff, i >> 8, 7, 255)

  private def vertices(data: ImDrawData): Seq[(x: Float, y: Float, u: Float, v: Float)] = (0 until data.getCmdListsCount).flatMap { list =>
    val bytes = data.getCmdListVtxBufferData(list)
    (0 until data.getCmdListVtxBufferSize(list)).map(_ * 20).map(at => (bytes.getFloat(at), bytes.getFloat(at + 4), bytes.getFloat(at + 8), bytes.getFloat(at + 12)))
  }

  private def isNear(texel: Seq[Int], expected: Seq[Int]): Boolean = texel.lazyZip(expected).forall((a, b) => Math.abs(a - b) <= 1)
}
