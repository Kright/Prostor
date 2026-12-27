package me.kright.prostor.engine

/** The panels of an [[AppInspector]].
 *
 * @param x     where it opens, of a sheet of 122 to 61 letters that lies over the window and is made smaller to fit
 * @param width in the same; 0 for the whole window
 * @param height 0 for that of what it holds */
enum AppPanel(private[engine] val title: String, private[engine] val x: Float, private[engine] val y: Float, private[engine] val width: Float, private[engine] val height: Float) derives CanEqual {
  case Times extends AppPanel("Times", 1f, 1f, 38f, 28f)
  case Settings extends AppPanel("Settings", 1f, 30f, 38f, 30f)
  case Memory extends AppPanel("Memory", 40f, 1f, 36f, 20f)
  case Image extends AppPanel("Image", 40f, 22f, 36f, 25f)
  /** for an app whose environment is a `Smoke` */
  case Smoke extends AppPanel("Smoke", 40f, 48f, 36f, 12f)
  /** for an app that draws its [[ProstorApp.scene]] */
  case Scene extends AppPanel("Scene", 77f, 1f, 44f, 32f)
  /** for an app with an [[EarthSky]] */
  case Sky extends AppPanel("Sky", 77f, 34f, 44f, 26f)
  /** the field of view and how monitors stand, for a player; opened by name alone: `inspector.show(AppPanel.Monitors)` */
  case Monitors extends AppPanel("Screen", 69f, 7f, 52f, 0f)
  /** of the passes of the frame */
  case Graph extends AppPanel("Frame graph", 1f, 1f, 0f, 0f)
}
