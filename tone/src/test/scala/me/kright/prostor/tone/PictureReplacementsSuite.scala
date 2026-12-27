package me.kright.prostor.tone

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.*
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler}
import me.kright.prostor.tone.PaintedPictures.{grey, paint, pictureOf, shownOf}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class PictureReplacementsSuite extends VulkanGlslSuite {
  private val viewpoint = {
    val camera = Camera(Pga3dMotor.id, fovY = 0.8, aspect = 1.6)
    Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, 160, 100)))
  }

  private def textOf(name: String): String = ToneGlsl.shaders.flatMap(_.pieces).find(_.name == name).get.text

  /** a lamp in the dusk as an eye sees it, and how bright it was */
  private def lamp(replacements: GlslReplacement*)(using VulkanDevice): (shown: Seq[Float], nits: Double) = withScope { scope =>
    val compiler = new ReplacingCompiler(glsl, replacements.to(ArraySeq))
    val glare = scope(new Glare(compiler))
    val meter = scope(new Meter(compiler, glare, inFlight = 1))
    val tone = scope(new EyeTone(compiler, glare))
    val picture = scope(new HdrPicture("test", 160, 100, samples = 1))
    picture.exposure = 0.01
    paint(picture)((x, y) => grey(if (Math.abs(x - 80) < 4 && Math.abs(y - 50) < 4) 500 else 0.1))
    val shown = shownOf(scope, picture, VulkanFormat.Rgba32Float)
    device.queue.run("test/lamp") { list =>
      tone.prepare(list, viewpoint, picture)
      meter.measure(list, viewpoint, picture)
      tone.draw(list, picture, shown)
    }.await()
    assert(compiler.unused.isEmpty)
    (PaintedPictures.floatsOf(shown.whole).toSeq, meter.poll())
  }

  deviceTest("the curve of a screen in both tones, and the whole of a tone") {
    val light = "\nvec3 srgb(vec3 light) { return light; }"
    withScope { scope =>
      val picture = pictureOf(scope, width = 2, ArraySeq(grey(0.25), grey(0.5)))
      picture.exposure = 1e-6

      def shown(tone: ShaderCompiler => Tone, replacement: GlslReplacement): Seq[Float] = {
        val into = shownOf(scope, picture, VulkanFormat.Rgba32Float)
        val compiler = new ReplacingCompiler(glsl, ArraySeq(replacement))
        device.queue.run("test/tone")(scope(tone(compiler)).draw(_, picture, into))
        assert(compiler.unused.isEmpty)
        PaintedPictures.floatsOf(into.whole).toSeq
      }

      for (tone <- ArraySeq[ShaderCompiler => Tone](new PlainTone(_), new EyeTone(_))) {
        val seen = shown(tone, new GlslReplacement("srgb", light))
        for ((expected, i) <- Seq(0.25, 0.5).zipWithIndex) assert(Math.abs(seen(4 * i) - expected) < 1e-3, s"$seen")
      }
      val green = "layout(location = 0) out vec4 shown;\nvoid main() { shown = vec4(0.0, 1.0, 0.0, 1.0); }"
      assert(shown(new PlainTone(_), new GlslReplacement("tone.frag", green)) == Seq[Float](0, 1, 0, 1, 0, 1, 0, 1))
      assert(shown(new EyeTone(_), new GlslReplacement("eye_tone.frag", green)) == Seq[Float](0, 1, 0, 1, 0, 1, 0, 1))
    }
  }

  deviceTest("`srgb` is the code of an sRGB screen alone and leaves gamma as it is, `screen` is the last step for every screen") {
    withScope { scope =>
      val picture = pictureOf(scope, width = 2, ArraySeq(grey(0.25), grey(0.5)))
      picture.exposure = 1e-6
      val linear = new GlslReplacement("srgb", "vec3 srgb(vec3 light) { return light; }")
      val halved = new GlslReplacement("screen",
        s"#define onScreen engineOnScreen\n${textOf("screen")}\n#undef onScreen\nvec3 onScreen(ScreenData screen, vec3 light) { return engineOnScreen(screen, 0.5 * light); }")

      def greys(tone: ShaderCompiler => Tone, screen: Screen, replacements: GlslReplacement*): Seq[Double] = {
        val into = shownOf(scope, picture, VulkanFormat.Rgba32Float)
        device.queue.run("test/tone")(scope(tone(new ReplacingCompiler(glsl, replacements.to(ArraySeq)))).draw(_, picture, into, screen))
        val sent = PaintedPictures.floatsOf(into.whole).toSeq
        for (i <- 0 to 1) yield ReferenceScreen.nits(screen, sent.slice(4 * i, 4 * i + 3).map(_.toDouble))(1)
      }

      def areNear(some: Seq[Double], others: Seq[Double]): Boolean = some.zip(others).forall((a, b) => Math.abs(a / b - 1) < 2e-3)

      for (tone <- ArraySeq[ShaderCompiler => Tone](new PlainTone(_), new EyeTone(_)); gamma <- ArraySeq(1.0, 1.3)) {
        for (signal <- VulkanSignal.values) {
          val screen = Screen(signal, gamma = gamma)
          val plain = greys(tone, screen)
          val withLinear = greys(tone, screen, linear)
          if (signal.isHdr) assert(withLinear == plain)
          else assert(areNear(withLinear, plain.map(nits => screen.peak * SrgbCurve.toLinear(nits / screen.peak))))
          if (gamma == 1) assert(areNear(greys(tone, screen, halved), plain.map(_ / 2)), signal)
        }
      }
    }
  }

  deviceTest("each pass of the glare and the meter; copies of the engine's texts change nothing") {
    val before = lamp()
    val passes = ArraySeq("glare_gathered.frag", "glare_narrowed.frag", "glare_widened.frag")
    val copied = lamp((passes :+ "meter.comp" :+ "eye_field" :+ "glare_seen" :+ "picture_light").map(name => new GlslReplacement(name, textOf(name)))*)
    assert(copied.shown == before.shown && copied.nits == before.nits)

    for (name <- passes) {
      val darker = s"#define main engineMain\n${textOf(name)}\n#undef main\nvoid main() { engineMain(); ${if (name == passes(0)) "gathered" else "level"}.rgb *= 0.5; }"
      val (shown, nits) = lamp(new GlslReplacement(name, darker))
      assert(shown.sum < before.shown.sum, name)
      assert(nits < before.nits, s"$name: the meter reads the same glare")
    }

    val blind = lamp(new GlslReplacement("meter.comp", "layout(local_size_x = 8, local_size_y = 8) in;\nvoid main() {}"))
    assert(before.nits > 0 && blind.nits == 0 && blind.shown == before.shown)
  }
}
