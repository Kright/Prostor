package me.kright.prostor.text

import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuStruct

import scala.collection.immutable.ArraySeq

/** The shaders of [[ScreenText]]. */
object TextGlsl {
  private val field: GlslPiece = new GlslPiece("letter_field", ArraySeq.empty,
    s"""// gives: const float fieldEdge; const float fieldSteps; const float fieldReach
       |// of the bytes of a letter: what its edge is, what a texel inward adds, and how many texels outward there are
       |const float fieldEdge = ${LetterField.edge}.0;
       |const float fieldSteps = ${LetterField.steps}.0;
       |const float fieldReach = ${LetterField.reach}.0;
       |""".stripMargin)

  val vertex: GlslPiece = new GlslPiece("text.vert", ArraySeq(GpuStruct[TextPush]), GlslPiece.resource(TextGlsl.getClass, "text.vert"))

  val fragment: GlslPiece = new GlslPiece("text.frag", ArraySeq(GpuStruct[TextPush]), GlslPiece.resource(TextGlsl.getClass, "text.frag"), ViewGlsl.table, ViewGlsl.signal, field)

  val shaders: ArraySeq[GlslPiece] = ArraySeq(vertex, fragment)
}
