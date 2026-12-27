package me.kright.prostor.glsl

import me.kright.prostor.vulkan.{VulkanShaderStage, VulkanSpirv, VulkanTestThread}
import org.scalatest.BeforeAndAfterAll
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.ValueLayout.JAVA_INT
import java.util.concurrent.CountDownLatch

class ShadercCompilerSuite extends AnyFunSuite with BeforeAndAfterAll {
  private val glsl = new ShadercCompiler

  override def afterAll(): Unit = glsl.close()

  private def errorOf(text: String): String = {
    intercept[IllegalArgumentException](glsl.compile(VulkanShaderStage.Compute, text, "test.comp")).getMessage.nn
  }

  private def wordsOf(spirv: VulkanSpirv): Seq[Int] = spirv.words.toArray(JAVA_INT).toSeq

  test("each stage compiles into SPIR-V that knows its stage and its name") {
    for (stage <- VulkanShaderStage.values) {
      val spirv = glsl.compile(stage, "#version 460\nvoid main() {}\n", "empty")
      assert(spirv.stage == stage && spirv.name == "empty" && wordsOf(spirv).head == 0x07230203)
    }
  }

  test("an error names the text and the line, and all errors are there") {
    val message = errorOf("#version 460\nvoid main() {\n  int a = missing;\n  int b = absent;\n}\n")
    assert(message.startsWith("test.comp:3: error: 'missing'") && message.contains("\ntest.comp:4: error: 'absent'"), message)
  }

  test("a part named by #line is named by the error in it") {
    val text = "#version 460\n#extension GL_GOOGLE_cpp_style_line_directive : require\n#line 1 \"light\"\nfloat light() {\n  return missing;\n}\n#line 1 \"main\"\nvoid main() {}\n"
    assert(errorOf(text).startsWith("light:2: error: 'missing'"))
  }

  test("a warning is an error") {
    assert(errorOf("#version 460\n#extension GL_NO_such_extension : enable\nvoid main() {}\n").contains("test.comp:2: error"))
  }

  test("a text larger than the stack of LWJGL compiles") {
    val long = "#version 460\n" + "// a line that says nothing at all\n" * 10_000 + "void main() {}\n"
    assert(wordsOf(glsl.compile(VulkanShaderStage.Compute, long, "long.comp")).nonEmpty)
  }

  test("eight threads compile at once by one compiler and get what one thread gets") {
    def text(i: Int): String = s"#version 460\nlayout(local_size_x = ${i + 1}) in;\nshared int sums[${i + 1}];\nvoid main() { sums[$i] = $i; }\n"

    def compiled(i: Int): Seq[Int] = wordsOf(glsl.compile(VulkanShaderStage.Compute, text(i), s"$i.comp"))

    val expected = (0 until 64).map(compiled)
    val results = new Array[Seq[Int]](64)
    val threads = (0 until 8).map(t => new Thread(() => for (i <- t until 64 by 8) results(i) = compiled(i)))
    threads.foreach(_.start())
    threads.foreach(_.join())
    assert(results.toSeq == expected)
  }

  test("a compiler that is closed refuses by name, and its close waits for the texts another thread compiles") {
    val closed = new ShadercCompiler
    val long = "#version 460\nvoid main() {\n" + "  { int a = 1; a += 2; }\n" * 2000 + "}\n"
    val begun = new CountDownLatch(1)
    val thread = new VulkanTestThread("compiles")({
      val refused = intercept[IllegalStateException](while (true) {
        begun.countDown()
        closed.compile(VulkanShaderStage.Compute, long, "long.comp")
      })
      assert(refused.getMessage == "long.comp: the compiler of shaders is closed")
    })
    begun.await()
    Thread.sleep(5)
    closed.close()
    closed.close()
    thread.join()
  }
}
