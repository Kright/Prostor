package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.tone.PaintedPictures.{grey, pictureOf, shownOf, stored}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import scala.collection.immutable.ArraySeq
import scala.util.Random

class ScreenToneSuite extends VulkanGlslSuite {
  private val nitsOfWhite = 8000.0
  private val random = new Random(5)
  private val colors = ArraySeq.fill(2048) {
    val light = Math.pow(2, random.between(-9.0, 8.0))
    Seq.fill(3)(light * Math.pow(random.nextDouble(), 2)).map(stored)
  }
  private val screens = ArraySeq(
    Screen(VulkanSignal.Srgb8, white = 120, peak = 300),
    Screen(VulkanSignal.Srgb10, white = 250, peak = 200),
    Screen(VulkanSignal.Hdr10, peak = 1000),
    Screen(VulkanSignal.Hdr10, white = 100, peak = 4000),
    Screen(VulkanSignal.ScRgb, peak = 600),
    Screen(VulkanSignal.ScRgb, white = 480, peak = 480))
  private val corrections = ArraySeq[Screen => Screen](
    _.copy(gamma = 1.25),
    _.copy(gamma = 0.8, black = 1),
    screen => screen.copy(black = 0.049 * Math.min(screen.white, screen.peak)),
    _.copy(saturation = 0.7, red = 0.9, green = 0.95),
    _.copy(black = 0.5, gamma = 1.1, saturation = 0.85, blue = 0.8))

  /** what is sent for each colour */
  private def sent(colors: ArraySeq[Seq[Double]], screen: Screen, tone: ShaderCompiler => VulkanDevice ?=> Tone = EyeTone(_), nitsOfWhite: Double = nitsOfWhite)(using VulkanDevice): ArraySeq[Seq[Double]] =
    withScope { scope =>
      val width = Math.min(colors.size, 1024)
      val picture = pictureOf(scope, width, colors ++ ArraySeq.fill((width - colors.size % width) % width)(grey(0)))
      picture.exposure = 1 / nitsOfWhite
      val into = shownOf(scope, picture, VulkanFormat.Rgba32Float)
      val drawn = scope(tone(glsl))
      device.queue.run("test/screen")(drawn.draw(_, picture, into, screen))
      val texels = PaintedPictures.floatsOf(into.whole)
      colors.indices.to(ArraySeq).map(i => Seq.tabulate(3)(channel => texels(i * 4 + channel).toDouble))
    }

  private def nits(colors: ArraySeq[Seq[Double]], screen: Screen)(using VulkanDevice): ArraySeq[Seq[Double]] =
    sent(colors, screen).map(ReferenceScreen.nits(screen, _))

  /** of the step an eye sees, about: by the curve that was made of such steps */
  private def isNear(seen: Seq[Double], expected: Seq[Double]): Boolean =
    seen.zip(expected).forall((a, b) => Math.abs(a - b) < 0.02 + 0.004 * expected.max)

  deviceTest("a neutral screen is sRGB and changes no bit of any light") {
    withScope { scope =>
      val program = scope(new CoveringProgram("test/neutral", ScreenToneSuite.isSame, glsl))
      val picture = pictureOf(scope, 1024, ArraySeq.tabulate(1024 * 64)(i => if (i < 1024) grey(i / 1023.0) else Seq.fill(3)(64 * Math.pow(random.nextDouble(), 8))))
      val same = shownOf(scope, picture)
      val pass = new VulkanRenderPass("test/same", ArraySeq(VulkanAttachment(same.whole, VulkanLoad.Discard)))
      device.queue.run("test/neutral") { list =>
        val onto = list.write(Screen.neutral.data)
        list.render(pass)(render => program.draw(render)(TonePush(onto, picture.resolved.whole.textureArray, 0, 0, Pad())))
      }
      val seen = VulkanTestPixels.of(same.whole)
      assert(seen.all.forall(it => seen.rgba(it.x, it.y) == Seq(255, 255, 255, 255)))
    }
  }

  deviceTest("PQ and scRGB hold cd/m2 as their documents say, and in 10 bits to a step") {
    val screen = Screen(VulkanSignal.Hdr10, white = 1000, peak = 10_000)
    // the inverse EOTF of SMPTE ST 2084; 203 and 1000 cd/m2 are the 58 and 75 % of ITU-R BT.2408
    val published = ArraySeq(0.0 -> 0.0, 1.0 -> 0.14995, 10.0 -> 0.2997, 100.0 -> 0.5081, 203.0 -> 0.5807, 1000.0 -> 0.7518, 4000.0 -> 0.9026)
    val whites = published.map((nits, _) => grey(nits / 1000))
    for ((seen, (nits, code)) <- sent(whites, screen, nitsOfWhite = 1e8).zip(published)) assert(seen.forall(channel => Math.abs(channel - code) < 2e-4), s"$nits cd/m2: $seen")
    for ((seen, (nits, _)) <- sent(whites, screen.copy(signal = VulkanSignal.ScRgb), nitsOfWhite = 1e8).zip(published)) assert(Math.abs(seen(1) * 80 - nits) <= 6e-4 * nits)

    withScope { scope =>
      val picture = pictureOf(scope, 1024, colors)
      picture.exposure = 1 / nitsOfWhite
      val tone = scope(new EyeTone(glsl))
      val floats = sent(colors, screen)
      for (format <- ArraySeq(VulkanFormat.Rgb10A2, VulkanFormat.Bgr10A2)) {
        val into = shownOf(scope, picture, format)
        device.queue.run("test/bits")(tone.draw(_, picture, into, screen))
        val texels = VulkanTestPictures.read(into.whole)
        val first = if (format == VulkanFormat.Rgb10A2) 0 else 2
        for ((float, i) <- floats.zipWithIndex; channel <- 0 until 3) {
          val packed = java.nio.ByteBuffer.wrap(texels).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(i * 4)
          assert(Math.abs((packed >>> 10 * Math.abs(first - channel) & 1023) - float(channel) * 1023) < 1)
        }
      }
    }
  }

  deviceTest("every colour comes out in cd/m2 as doubles make it, on each kind of screen, corrected and not") {
    for (screen <- screens; correct <- ((it: Screen) => it) +: corrections) {
      val corrected = correct(screen)
      val off = nits(colors, corrected).zip(colors).filterNot((seen, color) => isNear(seen, ReferenceScreen.shownNits(corrected, color, nitsOfWhite)))
      assert(off.isEmpty, s"$corrected: ${off.size}, ${off.headOption.map((seen, color) => s"$color $seen ${ReferenceScreen.shownNits(corrected, color, nitsOfWhite)}")}")
    }
  }

  deviceTest("a mid-tone has the same cd/m2 on all screens of one white; what is brighter takes the room up to the peak and is never cut") {
    val lights = ArraySeq.tabulate(1500)(i => stored(Math.pow(2, i / 100.0 - 7)))
    val sdr = nits(lights.map(grey), Screen.neutral).map(_(1))
    for (screen <- ArraySeq(Screen(VulkanSignal.Hdr10, peak = 1000), Screen(VulkanSignal.ScRgb, peak = 500))) {
      val hdr = nits(lights.map(grey), screen).map(_(1))
      for (i <- lights.indices if lights(i) <= 0.6) assert(Math.abs(hdr(i) - sdr(i)) < 0.02 + 0.002 * sdr(i), s"$screen: ${lights(i)}")
      for (i <- lights.indices if lights(i) <= 0.6 * screen.headroom) assert(Math.abs(hdr(i) - lights(i) * screen.white) < 0.02 + 0.002 * hdr(i), s"$screen: ${lights(i)}")
      for (i <- lights.indices if lights(i) > 1) assert(hdr(i) > 1.2 * sdr(i))
      assert(hdr.zip(hdr.drop(1)).forall((darker, brighter) => brighter > darker * 0.9999) && hdr.last > 0.95 * screen.peak && hdr.last < 1.001 * screen.peak)
    }
  }

  deviceTest("the knee is of the peak: 0.3 darkens a bright cloud on sRGB and on a dim HDR, and leaves them on HDR of 1000 cd/m2, where it is over white paper") {
    val clouds = ArraySeq(11_500.0, 25_700.0).map(nits => grey(nits / 18_000))

    def seen(screen: Screen, knee: Double): ArraySeq[Double] =
      sent(clouds, screen, compiler => { val tone = new EyeTone(compiler); tone.highlightsFrom = knee; tone }, nitsOfWhite = 18_000).map(ReferenceScreen.nits(screen, _)(1))

    for ((screen, isChanged) <- ArraySeq(Screen.neutral -> true, Screen(VulkanSignal.Hdr10, peak = 400) -> true, Screen(VulkanSignal.Hdr10, peak = 1000) -> false)) {
      val (usual, soft) = (seen(screen, 0.6), seen(screen, 0.3))
      info(s"$screen: ${usual.mkString(" ")} by 0.6, ${soft.mkString(" ")} by 0.3 cd/m2")
      assert(if (isChanged) soft.last < 0.9 * usual.last else soft == usual, screen)
    }
  }

  deviceTest("a line is of the white of paper at any exposure: on HDR to a hundredth, on sRGB bent as white is") {
    withScope { scope =>
      val lines = scope(new Lines(glsl))
      // the last one lies right below a step of B10G11R11F: cut off it is 1.3 % darker
      val shares = ArraySeq(1.0, 0.5, 77 / 255.0)
      for ((share, y) <- shares.zipWithIndex) lines.add(Pga3dPoint(-9, 1 - y, 5), Pga3dPoint(9, 1 - y, 5), LineColor(share, share, share), width = 6)
      for (format <- HdrPicture.colorFormats; ev <- ArraySeq(2.0, 15.0)) {
        val picture = scope(new HdrPicture("test/lines", 64, 64, samples = 1, colorFormat = format))
        picture.exposure = Exposure.ofEv100(ev)
        val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 1, aspect = 1), picture)
        device.queue.run("test/lines") { list =>
          list.render(picture.cleared)(_ => ())
          lines.draw(list, viewpoint, picture)
        }
        for ((tone, ofWhite) <- ArraySeq((scope(new PlainTone(glsl)), 0.926), (scope(new EyeTone(glsl)), 0.8));
             screen <- ArraySeq(Screen.neutral, Screen(VulkanSignal.Hdr10, white = 150, peak = 1000), Screen(VulkanSignal.ScRgb, peak = 600))) {
          val into = shownOf(scope, picture, VulkanFormat.Rgba32Float)
          device.queue.run("test/shown")(tone.draw(_, picture, into, screen))
          val texels = PaintedPictures.floatsOf(into.whole)
          def nitsAt(line: Int): Double = {
            val y = Math.round(32 - (1 - line) / 5.0 * 32 / Math.tan(0.5)).toInt
            ReferenceScreen.nits(screen, Seq.tabulate(3)(channel => texels((y * 64 + 32) * 4 + channel).toDouble))(1)
          }
          val white = if (screen.signal.isHdr) 1 else ofWhite
          assert(Math.abs(nitsAt(0) / screen.white - white) < 0.01, s"$screen, $format, ev $ev")
          for ((line, error) <- ArraySeq((1, 0.016), (2, 0.01))) {
            assert(Math.abs(nitsAt(line) / screen.white / SrgbCurve.toLinear(shares(line)) - 1) < error, s"$screen, $format, ev $ev, line $line")
          }
        }
      }
    }
  }

  deviceTest("more light is never darker and hue holds to 16 degrees, on every screen, corrected and not") {
    def hue(color: Seq[Double]): Double = {
      val lab = ReferenceEyeTone.oklab(color)
      Math.atan2(lab.z, lab.y)
    }

    val hues = Seq(Seq(1.0, 1.0, 1.0), Seq(1.0, 0.05, 0.02), Seq(0.05, 1.0, 0.1), Seq(0.1, 0.1, 1.0), Seq(1.0, 0.78, 0.34), Seq(1.0, 0.45, 0.12))
    for (screen <- screens; correct <- ((it: Screen) => it) +: corrections; color <- hues) {
      val corrected = correct(screen)
      val seen = nits(ArraySeq.tabulate(120)(i => color.map(_ * Math.pow(2, i / 8.0 - 8))), corrected)
      val light = seen.map(ReferenceEyeTone.luminance)
      assert(light.zip(light.drop(1)).forall((darker, brighter) => brighter > 0.997 * darker - 0.01), s"$corrected $color")
      assert(seen.flatten.forall(it => it > -0.02 - 0.004 * corrected.peak && it < 1.01 * corrected.peak + 0.02), s"$corrected $color")
      if (color == hues(4) && corrected == screen) {
        assert(seen.drop(32).take(80).forall(it => Math.abs(hue(it) - hue(color)) < Math.toRadians(16)), corrected)
      }
    }
  }

  deviceTest("gamma moves what is between black and white, black lifts the dark alone, a share takes from one colour, no saturation is grey") {
    val lights = ArraySeq(0.0, 0.001, 0.05, 0.2, 0.55).map(stored)
    val colors = lights.map(grey) :+ Seq(0.5, 0.1, 0.1)
    for (neutral <- ArraySeq(Screen(peak = 2 * Screen.paper), Screen(VulkanSignal.Hdr10, peak = 1000), Screen(VulkanSignal.ScRgb, peak = 1000))) {
      def seen(screen: Screen): ArraySeq[Seq[Double]] = nits(colors :+ grey(1), screen)
      val plain = seen(neutral)

      val brighter = seen(neutral.copy(gamma = 1.3))
      assert(brighter(0)(1) < 0.02 && (1 to 4).forall(i => brighter(i)(1) > 1.1 * plain(i)(1)) && Math.abs(brighter.last(1) / neutral.white - 1) < 0.005)
      val lifted = seen(neutral.copy(black = 0.5))
      assert(Math.abs(lifted(0)(1) - 0.5) < 0.02 && lifted(1)(1) > lifted(0)(1) + 0.02 && Math.abs(lifted(4)(1) / plain(4)(1) - 1) < 0.01)
      val balanced = seen(neutral.copy(green = 0.9))
      assert(Math.abs(balanced(4)(1) / plain(4)(1) - 0.9) < 0.005 && Math.abs(balanced(4)(0) / plain(4)(0) - 1) < 0.005)
      val less = seen(neutral.copy(saturation = 0))
      assert(isNear(less(5), grey(ReferenceEyeTone.luminance(plain(5)))))
    }
  }

  deviceTest("NaN, infinity and what is below zero spoil no screen: magenta of its white, black, and all is a number") {
    val broken = ArraySeq(Seq(Double.NaN, 0.1, 0.1), Seq(0.1, 0.1, Double.PositiveInfinity), Seq(0.3, -5.0, 0.3), grey(-1), grey(60_000), Seq(0.0, 0.0, 60_000.0))
    for (screen <- Screen.neutral +: screens; correct <- ((it: Screen) => it) +: corrections; tone <- ArraySeq[ShaderCompiler => VulkanDevice ?=> Tone](EyeTone(_), PlainTone(_))) {
      val corrected = correct(screen)
      val signals = sent(broken, corrected, tone)
      assert(signals.flatten.forall(_.isFinite), corrected)
      val light = if (screen.signal.isHdr) screen.white else screen.peak
      for (seen <- signals.take(2).map(ReferenceScreen.nits(corrected, _))) assert(isNear(seen, Seq(light, 0, light)), corrected)
      assert(signals(3).max < 0.4 && signals.flatten.max <= (if (screen.signal == VulkanSignal.ScRgb) screen.peak / 80 * 1.001 else 1.001), corrected)
    }
  }

  deviceTest("PlainTone is one curve of the peak as well: up to 0.8 of it a light is itself, above it never reaches it and keeps its hue") {
    for (screen <- screens) {
      val lights = ArraySeq(0.1, 0.5, 0.78, 1.5, 8.0).map(it => Seq(1.0, 0.5, 0.25).map(share => stored(it * share * screen.headroom)))
      val seen = sent(lights, screen, PlainTone(_)).map(ReferenceScreen.nits(screen, _))
      for (i <- 0 until 3) assert(isNear(seen(i), lights(i).map(_ * screen.white)), screen)
      for (i <- 3 until 5) assert(isNear(seen(i), Seq(1.0, 0.5, 0.25).map(_ * seen(i)(0))) && seen(i)(0) > 0.8 * screen.peak && seen(i)(0) < 1.001 * screen.peak, screen)
    }
  }

  deviceTest("displays of one description agree at the seam bit for bit, and a change of a screen makes no pipeline") {
    withScope { scope =>
      val (eye, plain) = (scope(new EyeTone(glsl)), scope(new PlainTone(glsl)))
      for ((tone, program) <- ArraySeq((eye, eye.program), (plain, plain.program))) {
        val picture = pictureOf(scope, 64, colors)
        picture.exposure = 1 / nitsOfWhite
        val screen = Screen(VulkanSignal.Hdr10, peak = 1000, black = 0.1, gamma = 1.1, red = 0.9)
        val whole = shownOf(scope, picture, VulkanFormat.Rgb10A2)
        val parts = ArraySeq("left", "right").map(label => scope(new VulkanImage(VulkanImageInfo(label, VulkanFormat.Rgb10A2, 32, picture.height, target = true))))
        device.queue.run("test/seam") { list =>
          tone.draw(list, picture, whole, screen)
          tone.drawPart(list, picture, parts(0), x = 0, y = 0, screen)
          tone.drawPart(list, picture, parts(1), x = 32, y = 0, screen)
        }
        val seen = VulkanTestPixels.of(whole.whole)
        for ((part, i) <- parts.map(it => VulkanTestPixels.of(it.whole)).zipWithIndex; at <- part.all) assert(part.rgba(at.x, at.y) == seen.rgba(at.x + 32 * i, at.y))

        for (other <- ArraySeq(screen.copy(white = 90), screen.copy(gamma = 0.9), screen.sent(VulkanSignal.Srgb10))) {
          device.queue.run("test/changed")(tone.draw(_, picture, whole, other))
          assert(!VulkanTestPictures.read(whole.whole).sameElements(VulkanTestPictures.read(parts(0).whole)))
        }
        assert(program.raw.pipelines.size == 1)
      }
    }
  }

  deviceTest("the pattern that hides bands is half a step of the signal, and none of scRGB") {
    withScope { scope =>
      val picture = pictureOf(scope, 64, ArraySeq.fill(64 * 64)(grey(0.05)))
      picture.exposure = 1 / nitsOfWhite
      for ((screen, codes) <- ArraySeq(Screen.neutral -> 255, Screen(VulkanSignal.Srgb10) -> 1023, Screen(VulkanSignal.Hdr10, peak = 1000) -> 1023, Screen(VulkanSignal.ScRgb, peak = 1000) -> 0)) {
        def seen(hidesBands: Boolean): Array[Float] = {
          val into = shownOf(scope, picture, VulkanFormat.Rgba32Float)
          device.queue.run("test/pattern")(scope(new EyeTone(glsl, hidesBands = hidesBands)).draw(_, picture, into, screen))
          PaintedPictures.floatsOf(into.whole)
        }
        val steps = seen(hidesBands = true).zip(seen(hidesBands = false)).map(_ - _)
        if (codes == 0) assert(steps.forall(_ == 0))
        else assert(steps.max * codes > 0.45 && steps.max * codes < 0.51 && steps.min * codes < -0.45 && steps.min * codes > -0.51)
      }
    }
  }

  deviceTest("refused by name: an image that cannot hold the signal") {
    withScope { scope =>
      val picture = pictureOf(scope, 4, ArraySeq.fill(4)(grey(0.5)))
      val tone = scope(new EyeTone(glsl))
      def refused(format: VulkanFormat, screen: Screen): String =
        intercept[IllegalArgumentException](device.queue.run("test/refused")(tone.draw(_, picture, shownOf(scope, picture, format), screen))).getMessage.nn

      assert(refused(VulkanFormat.Rgba8, Screen(VulkanSignal.Hdr10)) == "shown is Rgba8 and cannot hold Hdr10: make it Rgb10A2")
      assert(refused(VulkanFormat.Rgb10A2, Screen(VulkanSignal.ScRgb)) == "shown is Rgb10A2 and cannot hold ScRgb: make it Rgba16Float")
      assert(refused(VulkanFormat.Rgba8Srgb, Screen.neutral).contains("make it Rgba8"))
    }
  }
}


private object ScreenToneSuite {
  /** white where `onScreen` gives the bits of `srgb` */
  val isSame: GlslPiece = new GlslPiece("is_same.frag", ArraySeq(GpuStruct[TonePush]),
    """#extension GL_EXT_samplerless_texture_functions : require
      |layout(push_constant) uniform Push { TonePush push; };
      |layout(location = 0) out vec4 shown;
      |void main() {
      |  vec3 light = texelFetch(arrays[push.picture], ivec3(gl_FragCoord.xy, 0), 0).rgb;
      |  shown = vec4(equal(floatBitsToUint(onScreen(push.onto.at[0], light)), floatBitsToUint(srgb(light))), 1.0);
      |}
      |""".stripMargin, ViewGlsl.table, ToneGlsl.screen)
}
