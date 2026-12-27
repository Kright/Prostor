package me.kright.prostor.editor

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scenefile.*
import me.kright.prostor.remote.*

import java.nio.file.Files
import scala.collection.immutable.{ArraySeq, TreeMap}
import scala.reflect.ClassTag

/** What an agent may do to a scene: as much as its owner by keys, by lines of the file, each change a step of the same undo. The tools are the same whatever is open, and speak of the scene that is open now.
 *
 * @param open      a model alone has nothing to be changed
 * @param collector copies a scene with its files
 * @param inHand    what the owner is at, null for nothing: a change waits for its end, `patienceS` seconds at most
 * @param tell      the owner */
private[editor] final class SceneTools(app: ProstorApp, open: () => EditorDesk, collector: SceneCollector, inHand: () => String | Null, tell: String => Unit, patienceS: Double) {
  /** of the scene that was spoken of last, with what was told of it */
  private var spoken: SceneLines | Null = null

  val all: ArraySeq[RemoteTool] = ArraySeq(layoutTool, changeTool, undoTool, selectTool, saveTool, collectTool)

  private def desk: SceneDesk = open() match {
    case scene: SceneDesk => scene
    case other => throw new IllegalStateException(s"The owner looks at the model ${other.name} alone, there is no scene to be told or changed. They open one in the menu File of the editor")
  }

  /** for what only tells: from here on it is this scene that is spoken of */
  private def lines: SceneLines = {
    val (now, before) = (desk, spoken)
    if (before != null && (before.desk eq now)) before
    else {
      val anew = new SceneLines(now, new ToldLines)
      spoken = anew
      anew
    }
  }

  private def told: ToldLines = lines.told

  /** Of the scene that is open, for what changes it: an agent that has spoken of another one must not build in this by mistake. */
  private def scene: EditedScene = {
    val before = spoken
    if (before != null && !(before.desk eq desk)) throw new IllegalStateException(s"Nothing is changed: the owner has opened another scene since you asked, it is ${desk.name} now. `layout` tells it")
    lines.desk.scene
  }

  private def layoutTool: RemoteTool = {
    val name = RemoteParameter.text("name", "only things that have these letters in their names, small and capital alike")
    val group = RemoteParameter.text("group", "only things of this group, and of those below it: `yard` has `yard/lights` too")
    val around = RemoteParameter.point("around", "only things that are near this place of the world, metres, y up")
    val within = RemoteParameter.number("within", "how near to `around` the nearest side of a thing is, metres; 10 without it", 0, 1e6)
    RemoteTool("layout",
      "The scene as lines of its file, one a thing, in the form that `change` takes; the models of those things with their sizes, and, with nothing told, all there is to know: the sky, the groups, the files of models " +
        "that may be put. **Begin with it**, and ask it again before you change what the owner may have moved. In a large scene ask for a part by name, group or around a place: 200 things are told at most. " +
        "With `around` each thing is told with where it reaches in the world: so you see what is free.",
      ArraySeq(name, group, around, within)) { asked =>
      val (letters, itsGroup, place) = (asked.get(name).map(_.toLowerCase), asked.get(group), asked.get(around))
      val reach = asked.get(within).getOrElse(10.0)
      if (place.isEmpty && asked.get(within).nonEmpty) throw new IllegalArgumentException("layout: `within` is told with `around`, the place it is counted from")
      val wants = (thing: LayoutThing) => letters.forall(thing.name.toLowerCase.contains(_)) &&
        itsGroup.forall(group => thing.group != null && (thing.group.equals(group) || String.valueOf(thing.group).startsWith(s"$group/"))) &&
        place.forall(SceneLines.distance(_, lines.desk.sight.boxOf(thing.name)) <= reach)
      RemoteAnswer(lines.text(if (letters.isEmpty && itsGroup.isEmpty && place.isEmpty) null else wants, hasReach = place.nonEmpty))
    }
  }

  private def changeTool: RemoteTool = {
    val step = RemoteParameter.text("step", "what you do, in a few words: the owner reads it in the editor, \"a roof for the shed\"", isRequired = true)
    val put = RemoteParameter.text("put", "lines to put, each one object of JSON as above, with a line break between two; 100 or so at a time")
    val away = RemoteParameter.text("away", "names of things to take away, one a line")
    RemoteTool("change", SceneTools.aboutChange, ArraySeq(step, put, away), changes = true) { asked =>
      val name = asked(step).trim.nn
      if (name.isEmpty || name.length > SceneTools.longestStep || name.exists(_ < ' ')) throw new IllegalArgumentException(s"change: `step` is a line of 1 to ${SceneTools.longestStep} letters")
      if (asked.get(put).isEmpty && asked.get(away).isEmpty) throw new IllegalArgumentException("change: it needs `put`, `away` or both")
      afterOwner(change(name, asked.get(put).getOrElse(""), ArraySeq.from(asked.get(away).getOrElse("").linesIterator.map(_.trim.nn).filter(_.nonEmpty)).distinct))
    }
  }

  private def undoTool: RemoteTool = {
    val way = RemoteParameter.choice("way", "`back` without it: takes back the last step; `again`: does again what was taken back", ArraySeq("back", "again"))
    val step = RemoteParameter.text("step", "the name of that step as `layout` tells it. It is needed for a step of the owner, and for `again`, since the owner may have taken your step back: ask them first")
    RemoteTool("undo", "Takes back the last step of the scene, or does it again. The steps are one list of the owner's and yours; yours begin with \"agent: \".", ArraySeq(way, step), changes = true) { asked =>
      val isBack = !asked.get(way).contains("again")
      afterOwner {
        val next = if (isBack) scene.lastStep else scene.undoneStep
        if (next == null) throw new IllegalStateException(if (isBack) "There is no step to take back" else "There is nothing to do again")
        if (!asked.get(step).contains(next) && !(isBack && asked.get(step).isEmpty && next.startsWith(SceneTools.byAgent))) {
          throw new IllegalArgumentException(s"Nothing is changed: that step is \"$next\". If it is the one, and the owner agrees, tell its name in `step`")
        }
        if (isBack) scene.undo() else scene.redo()
        tell(s"an agent has ${if (isBack) "undone" else "done again"}: $next")
        val last = scene.lastStep
        shown(s"${if (isBack) "Taken back" else "Done again"}: \"$next\". ${if (last == null) "The scene is as it was opened" else s"The last step is \"$last\""}.")
      }
    }
  }

  private def selectTool: RemoteTool = {
    val names = RemoteParameter.text("names", "names of things to choose in place of those, one a line, the one that matters last; an empty text chooses nothing")
    RemoteTool("select",
      "What the owner has chosen in the editor, with its lines and where it reaches in the world: ask it when they say \"this one\" or \"these\". With `names` you choose, and the owner sees boxes around those: " +
        "to show what you mean, or what you have made. It is no step and changes nothing of the scene.",
      ArraySeq(names), changes = true) { asked =>
      asked.get(names).fold[RemoteAnswering](RemoteAnswer(lines.chosen)) { text =>
        val wanted = ArraySeq.from(text.linesIterator.map(_.trim.nn).filter(_.nonEmpty))
        afterOwner {
          requireThings(wanted)
          desk.chosen.choose(wanted)
          RemoteAnswer(lines.chosen)
        }
      }
    }
  }

  private def saveTool: RemoteTool = RemoteTool("save",
    "Writes the scene into its file, as Ctrl+S does, the steps of the owner too: do it when they ask for it. It writes no other file.", changes = true) { _ =>
    if (scene.file == null) throw new IllegalStateException("Nothing is saved: the scene is new and has no file. The owner gives it a name by Ctrl+S in the editor")
    if (scene.isOverwritten) throw new IllegalStateException(s"Nothing is saved: another program has written ${scene.name} since. The owner decides which stays, by Ctrl+S in the editor")
    if (!scene.hasChanges) RemoteAnswer("All is in the file already.")
    else {
      scene.saveAs(scene.file.nn)
      tell(s"saved by an agent, ${scene.file}")
      RemoteAnswer(s"Saved: ${scene.layout.things.size} things.")
    }
  }

  private def collectTool: RemoteTool = {
    val folder = RemoteParameter.text("folder", "the name of the new folder, no path; without it nothing is copied, and you are told how far the last one is or how it has ended")
    RemoteTool("collect",
      "Copies the scene as it is now, saved or not, with all files that its models need, into a new folder beside that of the scene, so that it can be given away or put into a game: do it when the owner asks for it. " +
        "The scene that is open stays the same, and its file is not written. Nothing that is there is written over; a folder elsewhere the owner chooses, by \"Collect into a folder…\" in the menu File.",
      ArraySeq(folder), changes = true) { asked =>
      asked.get(folder).fold[RemoteAnswering](RemoteAnswer(if (collector.text.isEmpty) "Nothing was collected yet." else collector.text)) { name =>
        if (!name.matches("[^/\\\\:\\p{Cntrl}]{1,80}") || name.startsWith(".") || name.isBlank) throw new IllegalArgumentException("collect: `folder` is a name of 1 to 80 letters, not a path, and does not begin with a dot")
        val there = SceneCollector.around(scene).resolve(name)
        if (Files.exists(there)) throw new IllegalArgumentException(s"Nothing is copied: $there is there already. Take another name")
        val why = if (collector.whyNotNow != null) collector.whyNotNow else collector.collect(scene, there)
        if (why != null) throw new IllegalStateException(s"Nothing is copied: $why")
        new CollectedAnswer(collector)
      }
    }
  }

  private def change(step: String, put: String, away: ArraySeq[String]): RemoteAnswer | ShownAnswer = {
    val before = scene.layout
    requireThings(away)
    val next = try away.foldLeft(before)(_.withoutThing(_)).withLines(put) catch {
      case e: LayoutException => throw new IllegalArgumentException(s"Nothing is changed. ${e.getMessage}")
    }
    val (sky, models) = (next.sky, changed(before.models, next.models))
    val things = changed(before.things, next.things)
    requireOffered(models)
    val replaced = (if (sky eq before.sky) None else Option(before.sky)) ++ models.flatMap(model => before.models.get(model.name)) ++
      things.flatMap(thing => before.things.get(thing.name)) ++ away.map(before.thing)
    requireTold(ArraySeq.from(replaced).distinct)

    val gone = away.filterNot(next.things.contains)
    if ((sky eq before.sky) && models.isEmpty && things.isEmpty && gone.isEmpty) RemoteAnswer("Nothing is another than before, so this is no step.")
    else {
      val name = s"${SceneTools.byAgent}$step"
      scene.put(next, name)
      tell(s"$name; Ctrl+Z takes it back")
      if (sky != null) told.tell(sky)
      (models ++ things).foreach(told.tell(_))
      val (instead, added) = things.map(_.name).partition(before.things.contains)
      val parts = ArraySeq("new" -> added, "in place of those before" -> instead, "taken away" -> gone, "models" -> models.map(_.name)).filter(_._2.nonEmpty)
      shown(s"Done, as the step \"$name\", not saved yet.${parts.map((what, names) => s"\n${names.size} $what: ${SceneLines.named(names)}").mkString}", models)
    }
  }

  /** what `next` has of its own: it shares all else */
  private def changed[T <: LayoutLine : ClassTag](before: TreeMap[String, T], next: TreeMap[String, T]): ArraySeq[T] =
    ArraySeq.from(next.iterator.filterNot((name, line) => before.get(name).exists(_ eq line)).map(_._2))

  /** what is thrown by `work` is the answer too */
  private def afterOwner(work: => RemoteAnswering): RemoteAnswering = new AfterOwner(inHand, patienceS, () => work)

  private def shown(text: String, models: ArraySeq[LayoutModel] = ArraySeq.empty): ShownAnswer =
    new ShownAnswer(app, () => (text +: scene.broken.filter(one => models.exists(_.name == one.model)).map(one => s"The model '${one.model}' cannot be read, magenta boxes stand for it: ${one.why.getMessage}")).mkString("\n"))

  private def requireThings(names: ArraySeq[String]): Unit = {
    val unknown = names.filterNot(scene.layout.things.contains)
    if (unknown.nonEmpty) throw new IllegalArgumentException(s"Nothing is changed: no thing is called ${SceneLines.named(unknown.map(name => s"'$name'"))}. `layout` with `name` finds things by a part of their names")
  }

  /** An agent takes no file of this disk but those that the owner has offered. */
  private def requireOffered(models: ArraySeq[LayoutModel]): Unit = {
    val before = scene.layout
    lazy val offered = desk.shelf.files.toSet ++ before.models.valuesIterator.map(before.fileOf)
    for (model <- models if !offered.exists(_.equals(before.fileOf(model)))) {
      throw new IllegalArgumentException(s"Nothing is changed: $model is to be of '${model.file}', which is neither of the scene nor in the folder ${desk.shelf.folder} of the owner's models. `layout` with nothing told has the files there are")
    }
  }

  private def requireTold(replaced: ArraySeq[LayoutLine]): Unit = {
    val other = replaced.filterNot(told.isTold)
    if (other.nonEmpty) {
      val shown = other.take(SceneTools.mostRefused)
      throw new IllegalArgumentException(s"Nothing is changed: ${other.size} of the lines that you put or take away are not as you know them, by the owner's hand or because you have not read them. ${
        if (shown.size < other.size) "Ask `layout`. Some of them" else "Begin with these"}:\n${shown.map(told.tell).mkString("\n")}")
    }
  }
}


private[editor] object SceneTools {
  private val byAgent = "agent: "
  private inline val longestStep = 80
  private inline val mostRefused = 30

  /** The lines in it are read by a test. */
  private[editor] val aboutChange: String =
    """Builds: puts lines of the scene, new or in place of those of the same name, and takes things away. One call is one step, which the owner sees by its name and takes back by Ctrl+Z. All is checked first: a mistake is told with its line, and then nothing is changed. Read by `layout` or `select` what you replace.
      |Metres, radians, y is up, and for who looks along +z, +x is at the left; the ground is mostly at y = 0. `thing` is a name that no other has. A shape stands at `at`: the middle of its bottom, so on a floor of 0.2 m y is 0.2. Its three numbers are its width along x, height, and depth along z, before it is turned. One line of each kind:
      |{"thing":"house/wall-back","box":[6,2.6,0.2],"material":{"color":[0.6,0.5,0.4],"roughness":0.9},"grid":true,"at":[0,0,1.9],"group":"house"}
      |{"thing":"house/roof-front","ramp":[6.4,1.4,2.2],"material":{"color":[0.35,0.08,0.05]},"at":[0,2.6,-1.1],"group":"house"}
      |{"thing":"house/roof-back","ramp":[6.4,1.4,2.2],"material":{"color":[0.35,0.08,0.05]},"at":[0,2.6,1.1],"yaw":3.14159,"group":"house"}
      |{"thing":"post-1","cylinder":[0.2,2.6,0.2],"at":[4,0,-3]}
      |{"thing":"tree-1","cone":[2,4,2],"material":{"color":[0.05,0.2,0.05]},"at":[6,1,3]}
      |{"thing":"globe-1","ball":[0.5,0.5,0.5],"at":[4,2.6,-3]}
      |{"thing":"lamp-1","lamp":{"candela":800,"kelvin":2700,"inner":0.5,"outer":0.8},"at":[2,3,-4],"pitch":-1.5708}
      |{"thing":"start","at":[0,0,-8],"own":{"kind":"start"}}
      |{"thing":"crate-1","box":[0.8,0.8,0.8],"material":{"color":[0.4,0.25,0.1]},"at":[-4,0,-2],"yaw":0.4}
      |{"sky":{"latitude":0.8,"day":172,"hour":15}}
      |- A ramp is a solid wedge: from nothing at its -z side up to its height at its +z side; the two above, back to back, are a gable roof whose ridge is along x.
      |- `yaw` turns +z towards -x: by 1.5708 what was its width lies along z. A wall along z needs none, it is a box with a small width and a long depth. `pitch` and `bank` tilt.
      |- There are no holes: a door or a window is left out between boxes, with a box over it, and one under a window. Let walls meet at corners, not overlap; two faces in one plane flicker.
      |- Optional: `material` with `color`, linear from 0 to 1, without it all is as light a grey as the ground, `roughness`, `metallic`, `emission` in cd/m2; `grid`, lines a metre apart; `yaw`, `pitch`, `bank`; `group`, a label; `own`, any JSON for the game. Only a thing of a `model` has `scale`.
      |- A model is a file, one of those that `layout` tells, with a name for its things: `{"model":"car","file":"props/car.glb"}`, then `{"thing":"car-1","model":"car","at":[3,0,0],"scale":1.1}`.
      |- A `lamp` shines along +z of its thing, by `pitch` -1.5708 down. A candle gives 1 cd, a bulb 60 to 100, a lantern of a street 1000 to 5000; at d metres that is candela / d² lux. `outer` makes a cone, radians from the axis, and `inner` is where it begins to fall; `color` may be in place of `kelvin`; `reach` is where its light ends, else at 1 lux. A model has them too, in each thing of it: `"lamps":[{"candela":60,"kelvin":2700}]`, with `node` of its file.
      |- `"materials":{"paint":{"color":[0.5,0,0]}}` changes materials of a file by their names, only what it tells.
      |- Look at what you have made by `picture`, with `from` and `to`, or with `node` and the name of a thing. If the owner drags or types, the change waits for them; if that takes long you are told.""".stripMargin
}
