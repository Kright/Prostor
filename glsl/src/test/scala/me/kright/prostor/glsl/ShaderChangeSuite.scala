package me.kright.prostor.glsl

import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.{GpuOutput, GpuStruct, Pad}

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq

final case class NumberPush(to: GpuOutput[Int], pad: Pad[8] = Pad()) derives GpuStruct

/** other texts for the programs of a device that is at work */
class ShaderChangeSuite extends VulkanGlslSuite {
  private val number = new GlslPiece("number", ArraySeq.empty, "// gives: int number()\nint number() { return 1; }")
  private val other = new GlslPiece("other", ArraySeq.empty, "// gives: int other()\nint other() { return 10; }")
  private val ofNumber = shader("of_number", "number()", number)
  private val ofBoth = shader("of_both", "number() + other()", number, other)
  private val ofOther = shader("of_other", "other()", other)

  private def shader(name: String, value: String, uses: GlslPiece*): GlslPiece = new GlslPiece(name, ArraySeq(GpuStruct[NumberPush]),
    s"""layout(local_size_x = 1) in;
       |layout(push_constant) uniform Push { NumberPush push; };
       |void main() { push.to.at[0] = $value; }""".stripMargin, uses*)

  private def giving(name: String, value: String): GlslReplacement = new GlslReplacement(name, s"int $name() { return $value; }")

  private def programOf(shader: GlslPiece, compiler: ShaderCompiler)(using VulkanDevice): VulkanProgram =
    new VulkanProgram(shader.name, ArraySeq(shader.compile(compiler, VulkanShaderStage.Compute)))

  private def answerOf(program: VulkanProgram)(using VulkanDevice): Int = withScope { scope =>
    val made = scope(new VulkanBuffer[Int]("test/made", 1))
    val readback = scope(new VulkanReadback("test/readback", 4))
    device.queue.run("test/run") { list =>
      list.writes(made).compute("run") { compute =>
        compute.bind(program)
        compute.push(NumberPush(made.output))
        compute.dispatch(1, 1, 1)
      }
      list.read(made.all, readback)
    }
    readback.await().get(ValueLayout.JAVA_INT, 0)
  }

  deviceTest("programs with the piece, and no others, are made anew and are the new ones after `take`; and back") {
    withScope { scope =>
      val compiler = new ReplacingCompiler(glsl, ArraySeq.empty)
      val programs = ArraySeq(ofNumber, ofBoth, ofOther).map(shader => scope(programOf(shader, compiler)))
      def answers: Seq[Int] = programs.map(answerOf)
      assert(answers == Seq(1, 11, 10))
      val before = programs.map(_.stages)

      val change = scope(compiler.change(ArraySeq(giving("number", "2"))))
      assert(change.size == 2 && answers == Seq(1, 11, 10) && compiler.replacements.isEmpty)
      change.take()
      assert(answers == Seq(2, 12, 10) && (programs(2).stages eq before(2)) && compiler.replacements.map(_.name) == ArraySeq("number"))
      assert(answerOf(scope(programOf(ofNumber, compiler))) == 2, "made later")

      val same = scope(compiler.change(ArraySeq(new GlslReplacement("number", "int number() { return 2; }", "moved/number.glsl"))))
      assert(same.size == 0, "the same text of another file")

      scope(compiler.change(ArraySeq(giving("other", "20")))).take()
      assert(answers == Seq(1, 21, 20))
      scope(compiler.change(ArraySeq.empty)).take()
      assert(answers == Seq(1, 11, 10))
    }
  }

  deviceTest("a text that is wrong in one of the shaders changes none of them and leaves nothing open") {
    withScope { scope =>
      val compiler = new ReplacingCompiler(glsl, ArraySeq(giving("number", "3")))
      val programs = ArraySeq(ofOther, ofBoth).map(shader => scope(programOf(shader, compiler)))
      val live = device.lifetimes.live.size
      val wrong = ArraySeq(giving("other", "4"), giving("number", "nothing"))
      assert(intercept[IllegalArgumentException](compiler.change(wrong)).getMessage.nn.startsWith("own number:1: error: 'nothing' : undeclared identifier"))
      assert(device.lifetimes.live.size == live && programs.map(answerOf) == Seq(10, 13))
      assert(compiler.replacements.map(_.name) == ArraySeq("number") && !compiler.isBehind)
    }
  }

  deviceTest("a change that is not taken is freed; a program closed meanwhile stays closed; one made meanwhile is behind") {
    withScope { scope =>
      val compiler = new ReplacingCompiler(glsl, ArraySeq.empty)
      val program = scope(programOf(ofNumber, compiler))
      val passing = programOf(ofNumber, compiler)
      val live = device.lifetimes.live.size
      compiler.change(ArraySeq(giving("number", "5"))).close()
      assert(device.lifetimes.live.size == live)

      val change = scope(compiler.change(ArraySeq(giving("number", "5"))))
      passing.close()
      val late = scope(programOf(ofNumber, compiler))
      change.take()
      assert(answerOf(program) == 5 && answerOf(late) == 1 && compiler.isBehind)
      scope(compiler.change(compiler.replacements)).take()
      assert(answerOf(late) == 5 && !compiler.isBehind && device.lifetimes.live.size == live)
    }
  }
}
