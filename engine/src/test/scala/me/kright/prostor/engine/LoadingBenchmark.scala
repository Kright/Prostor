package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.importer.DdsBytes
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.{VulkanNeeds, VulkanReport}

import java.lang.foreign.{Arena, MemorySegment}
import java.nio.file.{Files, Path}
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.LockSupport
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.jdk.CollectionConverters.*
import scala.util.{Random, Using}

/** What frames do while a model is loaded beside them: a turn may last no longer than two frames.
 *
 * Arguments: frames a second; a folder; "textures" or "meshes"; how many, textures of 2048 × 2048 in BC3 with mips, 5.6 MB each, from DDS files in
 * the folder, or meshes of 2 MB; in how many models at once; the MB a submit may load. "stacks" after them: where the thread of frames stands in turns of more than 5 ms. */
object LoadingBenchmark {
  @volatile private var turnBeganNs = 0L

  def main(args: Array[String]): Unit = {
    val periodNs = 1_000_000_000L / args(0).toInt
    val folder = Files.createDirectories(Path.of(args(1)))
    val count = args(3).toInt
    val files = if (args(2) == "textures") write(count, folder) else ArraySeq.empty[Path]
    val stacks = if (args.contains("stacks")) watched(Thread.currentThread) else null
    Using.resource(new ProstorApp("loading", 1280, 800, new HeadlessRun(frames = 1_000_000, loadsAtOnce = false),
      cache = null, needs = VulkanNeeds(loadedBytes = args(5).toLong << 20))) { app =>
      var next = System.nanoTime()
      var mostBytes = 0L
      var mostGpuNs = 0L

      /** @return its length in ms */
      def turn(): Double = {
        next = Math.max(next + periodNs, System.nanoTime())
        while (System.nanoTime() < next) LockSupport.parkNanos(next - System.nanoTime())
        turnBeganNs = System.nanoTime()
        app.nextFrame()
        app.draw(app.look(Pga3dTranslator.addVector(Pga3dVector(0, 2, -20)).toMotor, fovY = 1.0))
        val ms = (System.nanoTime() - turnBeganNs) / 1e6
        turnBeganNs = 0
        val frame = app.frames.history.completed
        if (frame != null) VulkanReport.of(frame).rows.find(_.label == "uploads").foreach { row =>
          mostBytes = Math.max(mostBytes, row.bytes)
          mostGpuNs = Math.max(mostGpuNs, row.gpuNs)
        }
        ms
      }

      def report(name: String, turns: ArrayBuffer[Double], seconds: Double): Unit = {
        val sorted = turns.sorted
        val late = sorted.count(_ > periodNs / 1e6)
        println(f"$name: $seconds%.2f s, ${turns.size} turns, the median ${sorted(turns.size / 2)}%.1f ms, $late longer than a frame, the longest ${sorted.takeRight(4).reverse.map(ms => f"$ms%.1f").mkString(", ")}; " +
          f"at most ${mostBytes / 1e6}%.0f MB in a submit, ${mostGpuNs / 1e6}%.1f ms of the GPU")
        mostBytes = 0
        mostGpuNs = 0
      }

      val standing = app.build("box")(Model(box, Material("box")))
      while (!standing.isLoaded) turn()
      for (_ <- 0 until 500) turn()
      report("nothing is loaded", ArrayBuffer.fill(300)(turn()), seconds = 300 * periodNs / 1e9)
      for (round <- 0 until 5) {
        val start = System.nanoTime()
        val models = ArraySeq.tabulate(args(4).toInt) { i =>
          app.build(s"part $i")(if (args(2) == "textures") textured(files.zipWithIndex.collect { case (file, k) if k % args(4).toInt == i => file })
            else meshes(count / args(4).toInt))
        }
        val turns = new ArrayBuffer[Double]()
        while (!models.forall(_.isLoaded)) turns += turn()
        val seconds = (System.nanoTime() - start) / 1e9
        for (_ <- 0 until 5) turns += turn()
        report(s"$count ${args(2)}, round $round", turns, seconds)
        models.foreach(_.close())
        report("  closed", ArrayBuffer.fill(30)(turn()), seconds = 0)
        if (stacks != null) {
          stacks.asScala.toSeq.sortBy(-_._2).take(6).foreach((stack, times) => println(s"    $times: $stack"))
          stacks.clear()
        }
      }
    }
    files.foreach(Files.delete)
  }

  private def watched(thread: Thread): ConcurrentHashMap[String, Int] = {
    val stacks = new ConcurrentHashMap[String, Int]()
    val watching = new Thread(() => while (true) {
      Thread.sleep(0, 500_000)
      val began = turnBeganNs
      if (began != 0 && System.nanoTime() - began > 5_000_000L) {
        val frames = thread.getStackTrace.nn.map(_.nn).filter(_.getClassName.nn.matches(".*(prostor|lwjgl).*")).take(5)
        if (turnBeganNs == began) stacks.merge(frames.map(frame => s"${frame.getFileName}:${frame.getLineNumber} ${frame.getMethodName}").mkString(" < "), 1, _ + _)
      }
    })
    watching.setDaemon(true)
    watching.start()
    stacks
  }

  private def textured(files: ArraySeq[Path])(using Arena): Model = {
    val shape = box
    modelOf(files.map { file =>
      val image = new EncodedImage(file.getFileName.toString, FileMemory.read(file))
      new MeshPart(shape, Material(image.name, baseColorMap = new Texture(image, Wrap.Repeat, Wrap.Repeat, smooth = true)))
    })
  }

  /** 25 000 loose triangles each: nothing to simplify, so most of the time is copying */
  private def meshes(count: Int)(using Arena): Model = {
    val material = Material("ground")
    val random = new Random(1)

    def mesh: Mesh = {
      val corners = FlatArray.from(Iterator.fill(75_000)(Pga3dPoint(random.nextDouble(), random.nextDouble(), random.nextDouble())))
      Mesh("loose", corners, Array.tabulate(75_000)(i => i), FlatArray.from(Iterator.fill(75_000)(Uv(0, 0))), normals = null)
    }

    modelOf(ArraySeq.fill(count)(new MeshPart(mesh, material)))
  }

  private def box(using Arena): Mesh = SolidMesh.box("box", Pga3dAABB(Pga3dPoint(0, 0, 0), Pga3dPoint(1, 1, 1)))

  private def modelOf(parts: ArraySeq[MeshPart]): Model = new Model(new Node("track", Placement.id, parts, ArraySeq.empty), notes = ArraySeq.empty)

  private def write(count: Int, folder: Path): ArraySeq[Path] = Using.resource(Arena.ofShared()) { memory =>
    val random = new Random(1)
    ArraySeq.tabulate(count) { i =>
      val levels = ArraySeq.tabulate(12) { level =>
        val bytes = random.nextBytes(TexelFormat.Bc3.byteSize(2048 >> level, 2048 >> level).toInt)
        memory.allocate(bytes.length, 4).copyFrom(MemorySegment.ofArray(bytes))
      }
      val image = new TexelImage(s"$i", 2048, 2048, TexelFormat.Bc3, srgb = true, levels)
      Files.write(folder.resolve(s"$i.dds"), DdsBytes.of(image))
    }
  }
}
