package me.kright.prostor.remote

import me.kright.prostor.engine.{AppSettings, ProstorApp}

import scala.collection.immutable.ArraySeq

/** `app.settings` as lines */
private[remote] object SettingsTool {
  private val change = RemoteParameter.text("change", "lines `name = value` with names of this list, one or several; the rest stays")

  def apply(app: ProstorApp): RemoteTool = RemoteTool("settings",
    "The settings of the picture as lines, `samples = 4`, `light.sun.side = 2048`, `light.sun = none` for no shadows of the sun, and with `change` other values, which hold until the program ends, and longer in one that keeps its settings in a file: put back what you have changed. **A change is seen by whoever sits before the " +
      "program**: to find out what a setting does change one, look, and put back the line that this has answered. Ask it when shadows are coarse or missing (`light.…`), edges are jagged (`samples`), " +
      "or versions change in sight (`lodPixels`).",
    ArraySeq(change), changes = true) { asked =>
    asked.get(change).fold[RemoteAnswering](RemoteAnswer(app.settings.text)) { lines =>
      val before = app.settings
      app.settings = changed(before, lines)
      new SettingsAnswering(app, before)
    }
  }

  private[remote] def changed(settings: AppSettings, lines: String): AppSettings = {
    val known = AppSettings.namesOf(settings.text) ++ AppSettings.namesOf(AppSettings().text)
    for (line <- lines.linesIterator if line.trim.nn.nonEmpty) {
      val at = line.indexOf('=')
      if (at < 0) throw new IllegalArgumentException(s"settings: \"${line.trim}\" is no line `name = value`")
      val name = line.substring(0, at).nn.trim.nn
      // `light.sun = none` is the name of a group
      val isGroupOff = line.substring(at + 1).nn.trim == "none" && AppSettings.parse(s"$name = none").text.linesIterator.contains(s"$name = none")
      if (!known.contains(name) && !isGroupOff) throw new IllegalArgumentException(s"settings: there is no `$name`; there are ${known.toSeq.sorted.mkString(", ")}")
    }
    settings.changedBy(lines)
  }
}


/** waits until frames are drawn by what was asked for */
private final class SettingsAnswering(app: ProstorApp, before: AppSettings) extends RemoteAnswering {
  override def poll(): RemoteAnswer | Null = {
    val failure = app.settingsFailure
    if (failure != null) throw new IllegalStateException(s"The settings are as before: ${failure.getMessage}")
    if (app.isChanging) null
    else {
      val (old, now) = (before.text.linesIterator.toSet, app.settings.text.linesIterator.toSet)
      if (old == now) RemoteAnswer("Nothing is another than before.")
      else RemoteAnswer(s"Now:\n${(now -- old).toSeq.sorted.mkString("\n")}\nbefore, to put back:\n${(old -- now).toSeq.sorted.mkString("\n")}")
    }
  }
}
