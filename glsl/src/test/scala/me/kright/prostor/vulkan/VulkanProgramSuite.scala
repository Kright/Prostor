package me.kright.prostor.vulkan

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq

class VulkanProgramSuite extends VulkanGlslSuite {
  deviceTest("a program reads records by address and writes others, all of them right") {
    withScope { scope =>
      val count = 1000
      val particles = scope(new VulkanBuffer[Particle]("test/particles", count))
      val seen = scope(new VulkanBuffer[Seen]("test/seen", count))
      val readback = scope(new VulkanReadback("test/readback", seen.all.bytes))
      val program = scope(computeProgram(pushing[ParticlePush](
        """if (i >= push.total) return;
          |  Particle p = push.particles.at[i];
          |  float weight = p.weights[0] + 2.0 * p.weights[1] + 3.0 * p.weights[2] + 4.0 * p.weights[3];
          |  push.seen.at[i] = Seen(vec3(p.cell) + p.place * push.scale + vec3(p.radius, weight, 0.0), p.id);""".stripMargin)))

      device.uploads.write(particles.all)(i => Particle(IVec3(i, -i, 2), 7 * i, Pga3dVector(0.5, i, 0.25), i / 8f, FixedArray[Float, 4](Array(1f, 0f, i.toFloat, 0f))))
      device.queue.run("test/particles") { list =>
        list.writes(seen).compute("test") { commands =>
          commands.bind(program)
          commands.push(ParticlePush(particles.address, seen.output, count, scale = 2f))
          commands.dispatch(count / 64 + 1, 1, 1)
        }
        list.read(seen.all, readback)
      }

      val results = GpuArray[Seen](readback.await())
      for (i <- 0 until count) {
        assert(results(i) == Seen(Pga3dVector(i + 1.0 + i / 8.0, -i + 2.0 * i + 1 + 3.0 * i, 2.5), 7 * i))
      }
    }
  }

  deviceTest("a structure by value and behind an address, which refers to one that refers to itself, is checked and walked") {
    withScope { scope =>
      val links = scope(new VulkanBuffer[Link]("test/links", 30))
      val chains = scope(new VulkanBuffer[Chain]("test/chains", 2))
      val sums = scope(new VulkanBuffer[Int]("test/sums", 3))
      val program = scope(computeProgram(pushing[ChainPush](
        main =
          """if (i == 0) push.sums.at[0] = sumOf(push.own);
            |  else if (i < 3) push.sums.at[i] = sumOf(push.others.at[i - 1]);""".stripMargin,
        functions =
          """int sumOf(Chain chain) {
            |  int sum = 0;
            |  LinkAt link = chain.first;
            |  for (int k = 0; k < chain.count; k++) {
            |    sum += link.at[0].value;
            |    link = link.at[0].next;
            |  }
            |  return sum;
            |}""".stripMargin)))

      def link(i: Int): GpuAddress[Link] = GpuAddress(links.address.bits + (i % links.count) * links.elementBytes)

      device.uploads.write(links.all)(i => Link(link(i + 7), value = i))
      device.uploads.write(chains.all)(i => Chain(link(i + 1), count = i + 3))
      device.queue.run("test/chains") { list =>
        list.writes(sums).compute("test") { commands =>
          commands.bind(program)
          commands.push(ChainPush(Chain(link(5), 5), chains.address, sums.output))
          commands.dispatch(1, 1, 1)
        }
      }

      def sum(first: Int, length: Int): Int = (0 until length).map(k => (first + 7 * k) % links.count).sum

      assert(read(sums.all) == Seq(sum(5, 5), sum(1, 3), sum(2, 4)))
    }
  }

  deviceTest("128 bytes of push constants arrive, and those of two programs in one list do not mix") {
    withScope { scope =>
      val sums = scope(new VulkanBuffer[Int]("test/sums", 2))
      val whole = scope(computeProgram(pushing[FullPush](
        "if (i > 0) return; int sum = 0; for (int k = 0; k < 30; k++) sum += push.values[k] * k; push.sums.at[0] = sum;")))
      val other = scope(computeProgram(pushing[CountPush]("if (i == 0) push.sums.at[1] = push.value;")))
      assert(GpuStruct[FullPush].kind.size == VulkanTable.pushBytes)

      device.queue.run("test/sums") { list =>
        list.writes(sums).compute("test") { commands =>
          commands.bind(whole)
          commands.push(FullPush(sums.output, FixedArray[Int, 30](Array.tabulate(30)(k => k + 1))))
          commands.dispatch(1, 1, 1)
          commands.bind(other)
          commands.push(CountPush(sums.output, value = 77))
          commands.dispatch(1, 1, 1)
        }
      }
      assert(read(sums.all) == Seq((0 until 30).map(k => k * (k + 1)).sum, 77))
    }
  }

  deviceTest("a program closed inside a list that is in flight outlives the list") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val sums = scope(new VulkanBuffer[Int]("test/sums", 2))
      val program = computeProgram(pushing[CountPush]("if (i < 2) push.sums.at[i] = push.value;"))
      val ticket = gate.holding {
        val ticket = device.queue.run("test/in flight") { list =>
          list.writes(sums).compute("test") { commands =>
            commands.bind(program)
            commands.push(CountPush(sums.output, value = 5))
            commands.dispatch(1, 1, 1)
          }
          program.close()
        }
        device.queue.flush()
        assert(device.lifetimes.waitingCount == 1)
        ticket
      }
      ticket.await()
      assert(device.lifetimes.waitingCount == 0 && read(sums.all) == Seq(5, 5))
    }
  }

  deviceTest("a dispatch without a program, without a push, after a push for another program, and a closed program are refused") {
    withScope { scope =>
      val sums = scope(new VulkanBuffer[Int]("test/sums", 1))
      val program = scope(computeProgram(pushing[CountPush]("push.sums.at[0] = push.value;")))
      val chain = scope(computeProgram(pushing[ChainPush]("push.sums.at[0] = push.own.count;")))
      val none = scope(computeProgram("layout(local_size_x = 1) in; void main() {}"))
      val closed = computeProgram("void main() {}")
      closed.close()

      device.queue.run("test/refusals") { list =>
        list.writes(sums).compute("test") { commands =>
          assert(intercept[IllegalStateException](commands.dispatch(1, 1, 1)).getMessage == "the list \"test/refusals\": no program is bound")
          assert(intercept[IllegalStateException](commands.push(CountPush(sums.output, 1))).getMessage == "the list \"test/refusals\": no program is bound")
          assert(intercept[IllegalStateException](commands.bind(closed)).getMessage == "test/program is bound, and it is closed")

          commands.bind(program)
          assert(intercept[IllegalStateException](commands.dispatch(1, 1, 1)).getMessage == "test/program runs, and nothing was pushed for it")
          commands.bind(none)
          commands.dispatch(1, 1, 1)
          commands.push(CountPush(sums.output, 1))
          commands.dispatch(1, 1, 1)

          commands.bind(program)
          commands.dispatch(1, 1, 1)
          commands.bind(chain)
          assert(intercept[IllegalArgumentException](commands.dispatch(1, 1, 1)).getMessage.startsWith(
            "test/program: test.comp: CountPush is not what the shader takes, the fields of CountPush are sums, value, pad, in the shader own, others, sums."))
          commands.bind(program)
          commands.dispatch(1, 1, 1)
        }
        list.compute("test/again") { commands =>
          assert(intercept[IllegalStateException](commands.dispatch(1, 1, 1)).getMessage.contains("no program is bound"))
          commands.bind(program)
          assert(intercept[IllegalStateException](commands.dispatch(1, 1, 1)).getMessage.contains("nothing was pushed for it"))
        }
      }
    }
  }

  deviceTest("a dispatch of more groups than the device takes, or of fewer than none") {
    withScope { scope =>
      val program = scope(computeProgram("layout(local_size_x = 1) in; void main() {}"))
      val most = device.physical.maxDispatch
      device.queue.run("test/groups")(_.compute("test") { commands =>
        commands.bind(program)
        for ((x, y, z) <- Seq((1, most.y + 1, 0), (0, 1, most.z + 1), (0, -1, 1))) {
          assert(intercept[IllegalArgumentException](commands.dispatch(x, y, z)).getMessage ==
            s"the list \"test/groups\": a dispatch of $x x $y x $z groups, and $device takes ${most.x} x ${most.y} x ${most.z} at most")
        }
        commands.dispatch(0, 1, 1)
      })
    }
  }

  deviceTest("a program of wrong stages, of no SPIR-V, and one that draws in a compute bracket are refused") {
    val vertex = glsl.compile(VulkanShaderStage.Vertex, "#version 460\nvoid main() { gl_Position = vec4(0.0); }", "test.vert")
    val compute = glsl.compile(VulkanShaderStage.Compute, "#version 460\nvoid main() {}", "test.comp")
    for (stages <- Seq(ArraySeq.empty[VulkanSpirv], ArraySeq(vertex, compute), ArraySeq(compute, compute))) {
      assert(intercept[IllegalArgumentException](new VulkanProgram("test/stages", stages)).getMessage.contains(
        s"test/stages: a program is Compute, or Vertex and Fragment, or Vertex alone, not ${stages.map(_.stage).mkString(", ")}"))
    }

    val zeros = new VulkanSpirv(VulkanShaderStage.Compute, "zeros.comp", java.lang.foreign.Arena.ofAuto().allocate(100, 4))
    assert(intercept[IllegalArgumentException](new VulkanProgram("test/zeros", ArraySeq(zeros))).getMessage.contains("zeros.comp is not SPIR-V"))
    for (bytes <- 24L until compute.words.byteSize by 4) {
      val cut = new VulkanSpirv(VulkanShaderStage.Compute, "cut.comp", compute.words.asSlice(0, bytes))
      assert(intercept[IllegalArgumentException](new VulkanProgram("test/cut", ArraySeq(cut))).getMessage.contains("cut.comp is cut or spoilt SPIR-V"))
    }
    assert(intercept[IllegalArgumentException](new VulkanSpirv(VulkanShaderStage.Compute, "heap.comp", MemorySegment.ofArray(Array(1)))).getMessage.contains("heap.comp"))

    val taken = new VulkanSpirv(VulkanShaderStage.Compute, "taken.comp", vertex.words)
    assert(intercept[IllegalArgumentException](new VulkanProgram("test/taken", ArraySeq(taken))).getMessage ==
      "test/taken: taken.comp: it is given as Compute, and there is no `main` of that stage in it")

    val fragment = glsl.compile(VulkanShaderStage.Fragment, "#version 460\nvoid main() { discard; }", "test.frag")
    withScope { scope =>
      scope(new VulkanProgram("test/both", ArraySeq(vertex, fragment)))
      val drawing = scope(new VulkanProgram("test/drawing", ArraySeq(vertex)))
      val refused = intercept[IllegalArgumentException](device.queue.run("test/drawing")(list => list.compute("test/draw")(_.bind(drawing))))
      assert(refused.getMessage.contains("test/drawing is a program of test.vert, it draws and does not compute"))
    }
  }

  deviceTest("a stage that breaks the rules is refused when its program is made, by the name of what is wrong") {
    val block = "`Lights lights` at the set 0, binding 5 is not in the table: a texture, a sampler and a storage image are declared by VulkanTable.glsl"
    val refusals = Seq(
      "layout(binding = 5) uniform Lights { float x; } lights; void main() { float y = lights.x; }" -> block,
      "layout(binding = 5) buffer Lights { float x; } lights; void main() { lights.x = 1.0; }" -> block,
      "layout(binding = 0) uniform sampler2D picture; void main() { texelFetch(picture, ivec2(0), 0); }" -> "`sampler2D picture` at the set 0, binding 0",
      "layout(binding = 0) uniform texture2D picture; void main() { texelFetch(picture, ivec2(0), 0); }" -> "`texture2D picture` at the set 0, binding 0",
      "layout(binding = 0) uniform texture3D volumes[]; void main() { texelFetch(volumes[1], ivec3(0), 0); }" -> "`texture3D[2] volumes` at the set 0, binding 0",
      "layout(set = 1, binding = 0) uniform texture2D others[]; void main() { texelFetch(others[1], ivec2(0), 0); }" -> "`texture2D[2] others` at the set 1, binding 0",
      "layout(binding = 1) uniform texture2D others[]; void main() { texelFetch(others[1], ivec2(0), 0); }" -> "`texture2D[2] others` at the set 0, binding 1",
      "layout(binding = 3, rgba8) uniform image2D kept[]; void main() { imageLoad(kept[1], ivec2(0)); }" -> "`image2D with a format[2] kept` at the set 0, binding 3",
      pushing[LongPush]("push.sums.at[0] = push.values[i];") -> "136 bytes of push constants, 128 at most: put the rest behind a GpuAddress",
      "layout(push_constant) uniform Push { int a; int b; }; void main() { int c = a + b; }" ->
        "the block of push constants holds one structure: `layout(push_constant) uniform Push { LampPush push; };`",
    )
    for ((text, message) <- refusals) {
      val refused = intercept[IllegalArgumentException](computeProgram(s"#extension GL_EXT_nonuniform_qualifier : require\n#extension GL_EXT_samplerless_texture_functions : require\n$text"))
      assert(refused.getMessage.startsWith("test/program: test.comp: ") && refused.getMessage.contains(message), refused.getMessage)
    }
  }

  deviceTest("a write through a GpuAddress is refused, wherever it hides") {
    val writes = Seq(
      "push.particles.at[i].radius = 1.0;" -> "",
      "push.particles.at[i] = push.particles.at[i + 1];" -> "",
      "push.particles.at[i].weights[2] += 1.0;" -> "",
      "ParticleAt copy = push.particles; copy.at[0].cell.y = 3;" -> "",
      "change(push.particles);" -> "void change(ParticleAt all) { all.at[3].place = vec3(0.0); }",
      "change(push.particles.at[3].place);" -> "void change(inout vec3 place) { place = vec3(0.0); }",
    )
    for ((main, functions) <- writes) {
      val refused = intercept[IllegalArgumentException](computeProgram(pushing[ParticlePush](main, functions)))
      assert(refused.getMessage == "test/program: test.comp: writes through ParticleAt, which is readonly: what a shader writes is a GpuOutput", main)
    }
  }
}
