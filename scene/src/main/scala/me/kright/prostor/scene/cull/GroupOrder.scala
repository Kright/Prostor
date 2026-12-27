package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.gpu.ObjectBounds


import scala.collection.immutable.ArraySeq

/** How the draws of a list are put in order: by rows, and among 64 objects by keys. `cull` counts by it and `commands` writes by it.
 *
 * Each bucket has two rows, of plain objects and of those in the middle of a switch, which take two commands: the finer version and the
 * coarser one. */
private[prostor] object GroupOrder {
  def rowOf(bucket: Int, isSwitching: Boolean): Int = (bucket - 1) * 2 + (if (isSwitching) 1 else 0)

  def bucketOf(row: Int): Int = row / 2 + 1

  def isSwitching(row: Int): Boolean = (row & 1) != 0

  /** for objects of one version */
  def commandsOf(isSwitching: Boolean): Int = if (isSwitching) 2 else 1

  /** Keys are equal for objects of one command. They grow with the first slot of the same chain in the group, whether it is seen or not,
   * and then with the version: so what else is seen never changes the order of two objects. */
  val glsl: GlslPiece = new GlslPiece("order_in_group", ArraySeq.empty,
    s"""// gives: bool isIn(uvec2 places, int place); bool isSwitching(int place); int commandsOf(int row); int rowOf(int place); shared int keys
       |// gives: void shareKey(int chain, ChosenVersion shown)
       |// takes: chosen_version, object_groups
       |shared int chains[${ObjectGroups.size}];
       |shared int keys[${ObjectGroups.size}];
       |
       |// all invocations of a group call it together
       |void shareKey(int chain, ChosenVersion shown) {
       |  int place = placeInGroup();
       |  chains[place] = chain;
       |  barrier();
       |  int first = 0;
       |  while (chains[first] != chain) first++;
       |  keys[place] = first << 23 | versionOf(shown) << 3 | int(isBeginning(shown)) << 2 | int(isEnding(shown)) << 1 | int(eighthsOf(shown) > 0);
       |  barrier();
       |}
       |
       |bool isSwitching(int place) { return (keys[place] & 1) != 0; }
       |
       |int rowOf(int place) {
       |  int bucket = ${ObjectBounds.bucket.glsl("chains[place]")};
       |  return (bucket - 1) * 2 + int(isSwitching(place));
       |}
       |
       |int commandsOf(int row) { return 1 + (row & 1); }
       |
       |${ObjectGroups.isIn}
       |""".stripMargin, ObjectGroups.glsl, ObjectBounds.glsl, ChosenVersion.glsl)

  /** The end of a `main` that counts the commands of `lists`: the bits of each list are in `shared uint seen[]`, two words a list.
   *
   * @param push has `counts`, for each list, row and group */
  def counting(push: String): String =
    s"""  // the first one that a list sees of a key brings its commands
       |  uvec2 earlier = uvec2(0u);
       |  for (int k = 0; k < place; k++) if (keys[k] == keys[place]) earlier[k >> 5] |= 1u << (k & 31);
       |  int row = rowOf(place);
       |  for (uint left = lists; left != 0u; left &= left - 1u) {
       |    int list = findLSB(left);
       |    if (((seen[2 * list] & earlier.x) | (seen[2 * list + 1] & earlier.y)) == 0u) {
       |      atomicAdd($push.counts.at[(list * $push.rows + row) * groups + group], commandsOf(row));
       |    }
       |  }""".stripMargin
}
