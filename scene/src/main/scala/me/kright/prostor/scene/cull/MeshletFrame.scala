package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{CullView, LodVersion, VersionMeshlets}
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectPlace}
import me.kright.prostor.vulkan.DrawIndexed
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

/** What all passes over pieces read and write, for one culling.
 *
 * @param meshlets  of the version of the same number
 * @param words     of the pool, with the pieces
 * @param eyes      of `views`
 * @param seen      as in [[CommandsPush]]
 * @param counts    of commands, for each list, row and 64 objects
 * @param starts    of batches, for each bucket and 64 objects: how many there are, and then where they begin
 * @param firsts    for each object its first batch, -1 for one that is drawn whole
 * @param bits      two words for each batch and list: the pieces that are seen
 * @param runs      for each list, with one place more than there are batches: how many runs a batch has, and then how many are before it
 * @param gaps      for each list and first batch of an object: where the runs of it begin among the commands, less those that are before it in `runs`
 * @param leftOut   as `runs`, what is not seen of each batch, written if `isCounted`
 * @param room      for batches
 * @param places    where the objects that go by pieces stand in `drawn`: that of the batch 0
 * @param depthShift from the number of a list to that of the list its depth is drawn by, 0 for the same
 * @param least     pieces of a version that is not drawn whole
 * @param snap      pixels: a triangle narrower than this on the picture may turn over
 * @param isCounted whether `leftOut` is written */
private[scene] final case class MeshletFrame(origin: IVec3, objects: Int,
                                             bounds: GpuAddress[ObjectBounds], chosen: GpuAddress[ChosenVersion], stands: GpuAddress[ObjectPlace],
                                             versions: GpuAddress[LodVersion], meshlets: GpuAddress[VersionMeshlets], words: GpuAddress[Int],
                                             views: GpuAddress[CullView], eyes: GpuAddress[PyramidView], buckets: GpuAddress[MeshletBucket], seen: GpuAddress[Int],
                                             drawn: GpuOutput[DrawnObject], commands: GpuOutput[DrawIndexed], counts: GpuOutput[Int],
                                             starts: GpuOutput[Int], firsts: GpuOutput[Int], batches: GpuOutput[MeshletBatch], bits: GpuOutput[Int],
                                             runs: GpuOutput[Int], gaps: GpuOutput[Int], leftOut: GpuOutput[MeshletsLeftOut],
                                             viewCount: Int, lists: Int, rows: Int, bucketCount: Int, samples: Int, room: Int, places: Int, depthShift: Int,
                                             least: Int, isCounted: Int, snap: Float, pad: Pad[4] = Pad()) derives GpuStruct


private[scene] object MeshletFrame {
  val glsl: GlslPiece = new GlslPiece("meshlet_frame", ArraySeq(GpuStruct[MeshletFrame], GpuStruct[MeshletPush]),
    s"""// gives: int batchesWanted(MeshletFrame frame, int bucket, ChosenVersion shown); int batchCountOf(MeshletFrame frame, int version)
       |// gives: bool isSeenBySome(MeshletFrame frame, int slot); int runsBefore(MeshletFrame frame, int list, int batch)
       |// takes: chosen_version
       |int batchCountOf(MeshletFrame frame, int version) { return (frame.meshlets.at[version].count + ${MeshletBatch.size - 1}) / ${MeshletBatch.size}; }
       |
       |// 0 for an object that is drawn whole
       |int batchesWanted(MeshletFrame frame, int bucket, ChosenVersion shown) {
       |  int room = frame.buckets.at[bucket].room;
       |  if (room == 0 || eighthsOf(shown) != 0 || frame.meshlets.at[versionOf(shown)].count < frame.least) return 0;
       |  int wanted = batchCountOf(frame, versionOf(shown));
       |  return wanted <= room ? wanted : 0;
       |}
       |
       |bool isSeenBySome(MeshletFrame frame, int slot) {
       |  int first = 2 * (slot / ${ObjectGroups.size} * frame.lists) + (slot % ${ObjectGroups.size} >> 5);
       |  int words = 0;
       |  for (int list = 0; list < frame.lists; list++) words |= frame.seen.at[first + 2 * list];
       |  return (words >> (slot & 31) & 1) != 0;
       |}
       |
       |int runsBefore(MeshletFrame frame, int list, int batch) { return frame.runs.at[list * (frame.room + 1) + batch]; }
       |""".stripMargin, ChosenVersion.glsl)

  /** of the passes that push nothing else */
  val pushed: GlslPiece = new GlslPiece("meshlet_frame_pushed", ArraySeq.empty,
    """// gives: MeshletFrame frame
      |layout(push_constant) uniform Push { MeshletPush push; };
      |MeshletFrame frame = push.frame.at[0];
      |""".stripMargin, glsl)

  /** the elements of a `MeshletStream` */
  val stream: GlslPiece = new GlslPiece("meshlet_stream", ArraySeq.empty,
    s"""// gives: struct Meshlet; Meshlet meshletAt(MeshletFrame with, VersionMeshlets of, int number)
       |// cone: the axis and the cutoff, 1 for a piece that is never turned away whole; narrowest: the least height of a triangle
       |struct Meshlet { vec3 center; float radius; vec4 cone; int firstIndex; int indexCount; float narrowest; };
       |
       |Meshlet meshletAt(MeshletFrame with, VersionMeshlets of, int number) {
       |  int first = of.firstWord + number * 8;
       |  return Meshlet(
       |    vec3(intBitsToFloat(with.words.at[first]), intBitsToFloat(with.words.at[first + 1]), intBitsToFloat(with.words.at[first + 2])),
       |    intBitsToFloat(with.words.at[first + 3]), unpackSnorm4x8(uint(with.words.at[first + 4])), with.words.at[first + 5], with.words.at[first + 6],
       |    intBitsToFloat(with.words.at[first + 7]));
       |}
       |""".stripMargin, glsl)
}
