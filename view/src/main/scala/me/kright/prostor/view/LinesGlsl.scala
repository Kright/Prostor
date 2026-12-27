package me.kright.prostor.view

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shaders of [[Lines]]. */
object LinesGlsl {
  private val seen: GlslPiece = new GlslPiece("line_seen", ArraySeq.empty,
    s"""// gives: struct LineSeen; const float lineWhite; const float lineNearer
       |// in pixels of the picture; the colour is multiplied by alpha; reach is half of the width
       |struct LineSeen { vec2 from; vec2 to; vec4 color; float reach; };
       |
       |// of the screen, as a picture stores it
       |const float lineWhite = ${HdrPicture.white};
       |// what a line is moved to the eye by, a share of the way: else what it lies on tears it
       |const float lineNearer = 0.005;
       |""".stripMargin)

  val vertex: GlslPiece = new GlslPiece("lines.vert", ArraySeq(GpuStruct[LinesPush]), GlslPiece.resource(LinesGlsl.getClass, "lines.vert"), ViewGlsl.views, ViewGlsl.signal, seen)

  val fragment: GlslPiece = new GlslPiece("lines.frag", ArraySeq.empty,
    """// gives: void main()
      |// takes: light, line_seen
      |layout(location = 0) flat in LineSeen line;
      |layout(location = 0) out vec4 color;
      |
      |// the share of the pixel that is nearer to the segment than its half width
      |void main() {
      |  vec2 at = gl_FragCoord.xy - line.from;
      |  vec2 along = line.to - line.from;
      |  float share = clamp(dot(at, along) / max(dot(along, along), 1e-6), 0.0, 1.0);
      |  color = line.color * clamp(line.reach + 0.5 - length(at - share * along), 0.0, 1.0);
      |  color.rgb = inFormat(color.rgb);
      |}
      |""".stripMargin, ViewGlsl.light, seen)

  val shaders: ArraySeq[GlslPiece] = ArraySeq(vertex, fragment)
}
