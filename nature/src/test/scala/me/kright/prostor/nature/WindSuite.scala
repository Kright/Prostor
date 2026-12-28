package me.kright.prostor.nature

import me.kright.prostor.engine.{HeadlessRun, ProstorApp, ProstorAppTests}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** x and z */
final case class LevelVector(x: Float, z: Float) derives GpuStruct

final case class WindPush(wind: GpuAddress[WindView], places: GpuAddress[LevelVector], to: GpuOutput[LevelVector]) derives GpuStruct

class WindSuite extends ProstorAppTests {
  private val asking = new GlslPiece("wind_asked", ArraySeq(GpuStruct[WindPush], GpuStruct[LevelVector]),
    """layout(local_size_x = 64) in;
      |layout(push_constant) uniform Push { WindPush push; };
      |void main() {
      |  uint i = gl_GlobalInvocationID.x;
      |  vec2 wind = windAt(push.wind, vec2(push.places.at[i].x, push.places.at[i].z));
      |  push.to.at[i] = LevelVector(wind.x, wind.y);
      |}""".stripMargin, NatureGlsl.wind)

  /** x and z of the wind at 64 · n places */
  private def ask(app: ProstorApp, wind: Wind, places: ArraySeq[LevelVector]): ArraySeq[LevelVector] = withScope { scope =>
    given VulkanDevice = app.device
    val asked = scope(new VulkanBuffer[LevelVector]("test/asked", places.size))
    val made = scope(new VulkanBuffer[LevelVector]("test/made", places.size))
    app.device.uploads.write(asked.all)(places(_))
    val program = scope(new VulkanProgram("test/wind", ArraySeq(asking.compile(app.glsl, VulkanShaderStage.Compute))))
    val readback = scope(new VulkanReadback("test/readback", 8L * places.size))
    app.device.queue.run("test/wind") { list =>
      list.writes(made).compute("wind") { compute =>
        compute.bind(program)
        compute.push(WindPush(wind.address, asked.address, made.output))
        compute.dispatch(places.size / 64, 1, 1)
      }
      list.read(made.all, readback)
    }
    val bytes = readback.await()
    ArraySeq.tabulate(places.size)(i => LevelVector(bytes.get(ValueLayout.JAVA_FLOAT, 8L * i), bytes.get(ValueLayout.JAVA_FLOAT, 8L * i + 4)))
  }

  private val places = {
    val random = new Random(1)
    ArraySeq.fill(4096)(LevelVector(random.between(-4000.0, 4000.0).toFloat, random.between(-4000.0, 4000.0).toFloat))
  }

  cardTest("gusts are the wind on average, never turn it round, and go with it as fast as it blows") { card =>
    Using.resource(headlessApp(card, run = new HeadlessRun(Int.MaxValue, dt = 0.1))) { app =>
      val wind = new Wind(app, x = 6, z = -2)
      emptyTurn(app)
      wind.follow()
      val before = ask(app, wind, places)
      val along = before.map(it => (it.x * 6 - it.z * 2) / 40)
      info(f"${along.min}%.2f to ${along.max}%.2f of it, on average ${along.sum / along.size}%.3f")
      assert(Math.abs(along.sum / along.size - 1) < 0.03 && along.min > 0.2 && along.min < 0.4 && along.max > 1.6 && along.max < 1.8)

      val gone = 1000 * 0.1
      for (_ <- 0 until 1000) {
        emptyTurn(app)
        wind.follow()
        wind.follow()
      }
      val after = ask(app, wind, places.map(it => LevelVector((it.x + 6 * gone).toFloat, (it.z - 2 * gone).toFloat)))
      for ((was, is) <- before.zip(after)) assert(Math.abs(was.x - is.x) < 0.02 && Math.abs(was.z - is.z) < 0.02, s"$was, $is")
      assert(ask(app, wind, places).zip(before).count((now, was) => Math.abs(now.x - was.x) > 0.3) > places.size / 2)
    }
  }

  cardTest("a wind that is changed has its gusts where they were") { card =>
    Using.resource(headlessApp(card, run = new HeadlessRun(Int.MaxValue))) { app =>
      val wind = new Wind(app, x = 5, z = 0)
      for (_ <- 0 until 30) {
        emptyTurn(app)
        wind.follow()
      }
      val before = ask(app, wind, places)
      wind.x = 10
      emptyTurn(app)
      wind.follow()
      val after = ask(app, wind, places.map(it => LevelVector((it.x + 10 * app.dt).toFloat, it.z)))
      for ((was, is) <- before.zip(after)) assert(Math.abs(2 * was.x - is.x) < 0.02)
      wind.x = 0
      emptyTurn(app)
      wind.follow()
      assert(ask(app, wind, places).forall(it => it.x == 0 && it.z == 0))
    }
  }
}
