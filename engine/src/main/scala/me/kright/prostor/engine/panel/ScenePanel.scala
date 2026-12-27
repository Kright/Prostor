package me.kright.prostor.engine.panel

import imgui.ImGui
import imgui.`type`.ImString
import imgui.flag.{ImGuiInputTextFlags, ImGuiTableColumnFlags, ImGuiTableFlags}
import me.kright.prostor.engine.{ProstorApp, SceneRecount, given}
import me.kright.prostor.scene.{CountText, SceneCounts, SceneView}

import java.util.NoSuchElementException
import scala.collection.immutable.ArraySeq

/** What the scene of an app draws, counted twice a second while the panel is open, and why a node of it is seen or not. */
final class ScenePanel(app: ProstorApp) extends AutoCloseable {
  private val recount = new SceneRecount(app, period = 0.5)
  private val ofEye = new PanelSlider("from the eye to the ground", from = 0, to = 100, "%.1f m")
  private val ofLamp = new PanelSlider("from a lamp to the end of its lines", from = 0.5, to = 100, "%.1f m")
  private val path = new ImString(256)
  private var answer = ""

  /** inside a window of ImGui, between `nextFrame` and `draw`, once the app has drawn its scene */
  def draw(): Unit = {
    drawViews()
    drawMarks()
    recount.update()
    val counts = recount.counts
    if (counts == null) ImGui.textUnformatted("counting") else draw(counts)

    drawShadows()
    drawRays()

    ImGui.separator()
    ImGui.setNextItemWidth(-1f)
    val isAsked = ImGui.inputTextWithHint("##node", "a node, as car/wheel_fl, and Enter: why is it seen or not?", path, ImGuiInputTextFlags.EnterReturnsTrue)
    if (isAsked) explain(path.get)
    if (answer.nonEmpty) ImGui.textWrapped(answer)
  }

  /** what is painted in place of light, and why some of it is not offered */
  private def drawViews(): Unit = {
    val views = app.scene.views
    val offered = ScenePanel.light +: SceneView.values.to(ArraySeq).filter(views.refusal(_) == null)
    PanelChoice.draw("shows", offered, app.view, "numbers of the scene in place of its light: the same draws once more, in colours whose meaning is told below the picture")(
      view => app.view = view, view => if (view == null) "light" else view.toString)
    for ((why, refused) <- SceneView.values.to(ArraySeq).filterNot(offered.contains).groupBy(views.refusal(_).nn)) ImGui.textWrapped(s"${refused.mkString(", ")}: not offered, $why")
  }

  private def drawMarks(): Unit = {
    val marks = app.marks
    ImGui.alignTextToFramePadding()
    ImGui.text("lines")
    def line(name: String, isOn: Boolean, hint: String)(ask: Boolean => Unit): Unit = {
      ImGui.sameLine()
      if (ImGui.checkbox(s"$name##lines", isOn)) ask(!isOn)
      ImGui.setItemTooltip(hint)
    }

    line("sun", marks.sun, "up to where each level of the sun's shadow is read, on the ground, in the colours of SunMaps")(marks.sun = _)
    line("lamps", marks.lamps, "where the map of each lamp looks and its side in texels; red: no map, it shines through walls")(marks.lamps = _)
    line("boxes", marks.boxes, "precise boxes and the side of the largest map of each; red: the common maps")(marks.boxes = _)
    line("covered", marks.covered, "balls around what is not drawn, for it is behind other things")(marks.covered = _)
    if (marks.sun) ofEye.draw(marks.eyeHeight)(marks.eyeHeight = _)
    if (marks.lamps) ofLamp.draw(marks.lampMetres)(marks.lampMetres = _)
  }

  /** @param path of a node: what [[ProstorApp.explain]] says of it is shown until the next one */
  def explain(path: String): Unit = {
    this.path.set(path)
    answer = try app.explain(app.scene.node(path)).toString catch {
      case e: NoSuchElementException => String.valueOf(e.getMessage).nn
    }
  }

  /** gives up the count under way; [[draw]] begins another */
  override def close(): Unit = {
    if (app.isSceneDrawn) app.lighting.isCounting = false
    recount.close()
  }

  private def drawShadows(): Unit = {
    app.lighting.isCounting = true
    val maps = app.lighting.counts
    if (ImGui.treeNode(s"${CountText.of(maps.size, "map")} of shadows drawn anew, ${CountText.of(maps.map(_.triangles).sum, "triangle")}###shadows")) {
      for (map <- maps) ImGui.textUnformatted(map.toString)
      ImGui.treePop()
    }
  }

  private def drawRays(): Unit = {
    val rays = app.rays
    if (rays != null && rays.refusal == null) {
      ImGui.textUnformatted(s"${CountText.of(rays.things, "thing")} for rays, ${CountText.of(rays.pending)} to be built, ${CountText.of(rays.bytes >> 20)} MB")
    }
  }

  private def draw(counts: SceneCounts): Unit = {
    ImGui.textUnformatted(s"${CountText.of(counts.objects, "object")} in the scene, ${CountText.of(counts.hidden)} hidden")
    if (ImGui.beginTable("views", 7, ScenePanel.tableFlags)) {
      ImGui.tableSetupColumn("view", ImGuiTableColumnFlags.WidthStretch)
      for (title <- ScenePanel.numbers) ImGui.tableSetupColumn(title, ImGuiTableColumnFlags.WidthFixed, ImGui.calcTextSizeX("000 000 000"))
      ImGui.tableHeadersRow()
      for (view <- counts.views) {
        ImGui.tableNextColumn()
        ImGui.textUnformatted(view.name)
        for (number <- Array(view.objects.toLong, view.beyond.map(_.objects.toLong).sum, view.covered.toLong, view.switching.toLong, view.draws.toLong, view.triangles)) {
          ImGui.tableNextColumn()
          ImGui.textUnformatted(CountText.of(number))
        }
      }
      ImGui.endTable()
    }
    for (view <- counts.views) {
      if (ImGui.treeNode(view.name)) {
        ImGui.textUnformatted(view.toString)
        ImGui.treePop()
      }
    }
  }
}


private object ScenePanel {
  private val light: SceneView | Null = null
  private inline val tableFlags = ImGuiTableFlags.RowBg | ImGuiTableFlags.BordersInnerV
  private val numbers = Array("drawn", "outside", "behind", "switching", "draws", "triangles")
}
