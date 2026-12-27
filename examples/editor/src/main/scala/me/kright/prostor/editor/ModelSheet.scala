package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.{ImGuiTableColumnFlags, ImGuiTableFlags, ImGuiTreeNodeFlags}
import me.kright.prostor.model.MaterialState
import me.kright.prostor.scene.{CountText, SceneModel}

import java.util.Locale

/** The [[ModelFacts]] of a model as a text of a panel, counted when another one comes. */
private[editor] final class ModelSheet {
  private var facts: ModelFacts | Null = null
  private var ofModel: SceneModel | Null = null

  /** within a window of ImGui */
  def draw(model: SceneModel): Unit = {
    if (!(model eq ofModel)) {
      ofModel = model
      facts = ModelFacts.of(model.model, model.notes)
    }
    val known = facts.nn
    ImGui.separatorText("what the loader has to say")
    if (known.notes.isEmpty) ImGui.textDisabled("nothing was left out or changed")
    for (note <- known.notes) {
      ImGui.bullet()
      ImGui.textWrapped(note)
    }
    drawSize(known)
    drawVersions(known)
    drawMaterials(known, model)
    drawMemory(known)
  }

  private def drawSize(known: ModelFacts): Unit = {
    val size = known.box.halfSize * 2.0
    ImGui.separatorText("size")
    ImGui.textUnformatted(ModelSheet.text("%.3f × %.3f × %.3f m", size.x, size.y, size.z))
    ImGui.setItemTooltip("along x, y, which is up, and z, which is forwards")
    ImGui.textUnformatted(ModelSheet.text("from y %.3f to %.3f m", known.box.min.y, known.box.max.y))
    ImGui.setItemTooltip("where its zero is: with 0 at the bottom it stands on what it is put on")
    ImGui.textUnformatted(s"${CountText.of(known.nodeCount, "node")}, ${known.meshCount} ${if (known.meshCount == 1) "mesh" else "meshes"}")
  }

  private def drawVersions(known: ModelFacts): Unit = {
    ImGui.separatorText("versions of its meshes")
    if (ImGui.beginTable("versions", 3, ModelSheet.tableFlags)) {
      header("version", "triangles", "off by")
      for ((version, i) <- known.versions.zipWithIndex) row(s"$i", ModelSheet.text("%,d", version.triangles), if (i == 0) "" else ModelSheet.text("%.1f mm", version.error * 1000))
      ImGui.endTable()
    }
  }

  private def drawMaterials(known: ModelFacts, model: SceneModel): Unit = {
    ImGui.separatorText(CountText.of(known.materials.size, "material"))
    for ((found, i) <- known.materials.zipWithIndex) {
      // a line of a layout may have changed it
      val material = model.materials.map(_.value).find(_.name == found.material.name).getOrElse(found.material)
      if (ImGui.treeNodeEx(s"${material.name}##$i", ImGuiTreeNodeFlags.DefaultOpen)) {
        val color = material.baseColor
        ImGui.textUnformatted(ModelSheet.text("%,d triangles%s", found.triangles, ModelSheet.wordOf(material.state)))
        ImGui.textUnformatted(ModelSheet.text("colour %.2f %.2f %.2f, roughness %.2f, metal %.2f", color.r, color.g, color.b, material.roughness, material.metallic))
        if (material.transmission > 0) ImGui.textUnformatted(ModelSheet.text("glass, lets %.2f through", material.transmission))
        for (map <- found.maps) ImGui.textUnformatted(s"$map, ${ModelSheet.megabytes(map.bytes)}")
        if (found.maps.isEmpty) ImGui.textDisabled("no maps")
        ImGui.treePop()
      }
    }
  }

  private def drawMemory(known: ModelFacts): Unit = {
    ImGui.separatorText("memory of the card")
    ImGui.textUnformatted(s"${ModelSheet.megabytes(known.size.geometry.bytes)} of meshes, ${ModelSheet.megabytes(known.size.imageBytes)} of images")
  }

  private def header(names: String*): Unit = {
    names.foreach(ImGui.tableSetupColumn(_, ImGuiTableColumnFlags.WidthStretch))
    ImGui.tableHeadersRow()
  }

  private def row(cells: String*): Unit = for (cell <- cells) {
    ImGui.tableNextColumn()
    ImGui.textUnformatted(cell)
  }
}


private object ModelSheet {
  private inline val tableFlags = ImGuiTableFlags.RowBg | ImGuiTableFlags.BordersInnerV

  private def text(format: String, values: Any*): String = format.formatLocal(Locale.ROOT, values*)

  private def megabytes(bytes: Long): String = text("%.2f MB", bytes / 1e6)

  private def wordOf(state: MaterialState): String = state match {
    case MaterialState.Opaque => ""
    case MaterialState.CutOut(threshold) => text(", cut out where alpha is under %.2f", threshold)
    case MaterialState.Blended => ", blended"
    case MaterialState.Marking(_) => ", a marking"
  }
}
