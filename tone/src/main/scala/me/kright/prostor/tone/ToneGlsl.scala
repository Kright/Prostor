package me.kright.prostor.tone

import me.kright.prostor.view.{HdrPicture, ViewGlsl}
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.vulkan.struct.GpuStruct
import me.kright.prostor.vulkan.VulkanSignal

import scala.collection.immutable.ArraySeq

/** The shaders of the passes over a whole picture. */
object ToneGlsl {
  val light: GlslPiece = new GlslPiece("picture_light", ArraySeq.empty,
    s"""// gives: const float white; const vec3 luminance; float conesShare(float nits); bool isBroken(vec3 stored); vec3 overLimit(vec3 stored, float limit)
       |// of the screen, as a picture stores it
       |const float white = ${HdrPicture.white};
       |const vec3 luminance = vec3(0.2126, 0.7152, 0.0722);
       |
       |// Cones see colours, rods none; the light grows and rods give no more, cones take over: by halves at 0.16 cd/m2, in the middle of the 0.005 to 5 where both see (CIE 191)
       |float conesShare(float nits) { return nits / (nits + 0.16); }
       |
       |// NaN or infinity: the exponent is all ones; isnan() may be taken away by a driver that expects no NaN
       |bool isBroken(vec3 stored) {
       |  return any(equal(floatBitsToUint(stored) & 0x7f800000u, uvec3(0x7f800000u)));
       |}
       |
       |// what a screen with this limit cannot show, in the colour of the whole; nothing of what is broken
       |vec3 overLimit(vec3 stored, float limit) {
       |  if (isBroken(stored)) return vec3(0.0);
       |  vec3 light = max(stored, 0.0);
       |  float largest = max(light.r, max(light.g, light.b));
       |  return largest > limit ? light * ((largest - limit) / largest) : vec3(0.0);
       |}
       |""".stripMargin)

  val cones: GlslPiece = new GlslPiece("cones", ArraySeq.empty, {
    def columns(rows: Array[Double]): String = ArraySeq.tabulate(9)(i => rows(3 * (i % 3) + i / 3)).mkString(", ")

    s"""// gives: const mat3 toCones; const mat3 fromCones; const float longsOfShorts; const vec2 colorsCounted
       |// colours of Rec. 709 into cones, each of which sees 1 in white, and back: LightColor
       |const mat3 toCones = mat3(${columns(LightColor.cones)});
       |const mat3 fromCones = mat3(${columns(LightColor.colors)});
       |// the line that lights lie near, and how much of `longs` and `shorts` a meter counts, 0 in the middle
       |const float longsOfShorts = ${LightColor.longsOfShorts};
       |const vec2 colorsCounted = vec2(${MeterReading.longsCounted}, ${MeterReading.shortsCounted});
       |""".stripMargin
  })

  val srgb: GlslPiece = new GlslPiece("srgb", ArraySeq.empty,
    """// gives: vec3 srgb(vec3 light)
      |// takes: signal
      |// what an sRGB screen is sent; one of HDR never calls it
      |vec3 srgb(vec3 light) { return toSrgb(light); }
      |""".stripMargin, ViewGlsl.signal)

  val screen: GlslPiece = new GlslPiece("screen", ArraySeq(GpuStruct[ScreenData]), text("screen.glsl"), light, ViewGlsl.signal, srgb)

  val glareGathered: GlslPiece = new GlslPiece("glare_gathered.frag", ArraySeq(GpuStruct[GlareGatheredPush]), text("glare_gathered.frag"),
    ViewGlsl.table, ViewGlsl.eyeField, light)

  /** A level out of the finer one: 1 5 10 10 5 1 each way, two texels a tap. Each texel gives all it has, wherever it stands. */
  val glareNarrowed: GlslPiece = level("glare_narrowed.frag",
    """  const float weights[3] = float[](6.0 / 32.0, 20.0 / 32.0, 6.0 / 32.0);
      |  vec4 sum = vec4(0.0);
      |  for (int y = 0; y < 3; y++) {
      |    for (int x = 0; x < 3; x++) sum += weights[x] * weights[y] * from(2.0 * gl_FragCoord.xy + vec2(x - 1, y - 1) * (5.0 / 3.0));
      |  }
      |  level = sum;""".stripMargin)

  /** Into a level out of the coarser one. With one tap instead of four halos are square. */
  val glareWidened: GlslPiece = level("glare_widened.frag",
    """  vec2 at = 0.5 * gl_FragCoord.xy;
      |  vec4 sum = from(at + vec2(-0.5, -0.5)) + from(at + vec2(0.5, -0.5)) + from(at + vec2(-0.5, 0.5)) + from(at + vec2(0.5, 0.5));
      |  level = 0.25 * push.strength * sum;""".stripMargin)

  val glareSeen: GlslPiece = new GlslPiece("glare_seen", ArraySeq(GpuStruct[GlareData]), text("glare_seen.glsl"), ViewGlsl.table, ViewGlsl.eyeField, light)

  val meter: GlslPiece = new GlslPiece("meter.comp", ArraySeq(GpuStruct[MeterPush]), text("meter.comp"), glareSeen, cones)

  val plainTone: GlslPiece = new GlslPiece("tone.frag", ArraySeq(GpuStruct[TonePush]), text("tone.frag"), ViewGlsl.table, screen)

  val eyeTone: GlslPiece = new GlslPiece("eye_tone.frag", ArraySeq(GpuStruct[EyeTonePush]), text("eye_tone.frag"), glareSeen, screen, cones)

  val screenChart: GlslPiece = new GlslPiece("screen_chart.frag", ArraySeq(GpuStruct[ScreenChartPush]), text("screen_chart.frag"), screen)

  val monitorChart: GlslPiece = new GlslPiece("monitor_chart.frag", ArraySeq(GpuStruct[MonitorChartPush]), text("monitor_chart.frag"), ViewGlsl.eyeField, screen)

  val mips: GlslPiece = new GlslPiece("mip.frag", ArraySeq(GpuStruct[MipPush]), text("mip.frag"), ViewGlsl.light, ViewGlsl.table)

  val shaders: ArraySeq[GlslPiece] = ArraySeq(CoveringProgram.vertex, plainTone, eyeTone, screenChart, monitorChart, glareGathered, glareNarrowed, glareWidened, meter,
    mips)

  private def level(name: String, body: String): GlslPiece = new GlslPiece(name, ArraySeq(GpuStruct[GlareLevelPush]),
    s"""// gives: void main()
       |// takes: table
       |#extension GL_EXT_multiview : require
       |layout(push_constant) uniform Push { GlareLevelPush push; };
       |layout(location = 0) out vec4 level;
       |
       |// black outside: nobody knows what is there
       |vec4 from(vec2 texel) {
       |  vec2 size = vec2(textureSize(sampler2DArray(arrays[push.from], samplers[push.linear]), 0).xy);
       |  return textureLod(sampler2DArray(arrays[push.from], samplers[push.linear]), vec3(texel / size, gl_ViewIndex), 0.0);
       |}
       |
       |void main() {
       |$body
       |}
       |""".stripMargin, ViewGlsl.table)

  private def text(file: String): String = GlslPiece.resource(ToneGlsl.getClass, file)
}
