package me.kright.prostor.editor

import java.awt.datatransfer.{DataFlavor, Transferable}
import java.awt.dnd.*
import java.awt.event.InputEvent
import java.awt.{Color, Point, Robot}
import java.nio.file.Path
import java.util.concurrent.{CountDownLatch, TimeUnit}
import javax.swing.{JWindow, SwingUtilities}

/** A file manager in a process of its own, as poor as can be: `x y file…` drags the files out of its window by the mouse of the display and lets them go there. */
object FileDragger {
  private val uris = new DataFlavor("text/uri-list;class=java.lang.String")

  def main(args: Array[String]): Unit = {
    val (x, y) = (args(0).toInt, args(1).toInt)
    val list = args.drop(2).map(Path.of(_).toUri.toASCIIString).mkString("", "\r\n", "\r\n")
    val (isLetIn, isOver) = (new CountDownLatch(1), new CountDownLatch(1))
    val files = new Transferable {
      override def getTransferDataFlavors: Array[DataFlavor] = Array(uris)
      override def isDataFlavorSupported(flavor: DataFlavor): Boolean = uris.equals(flavor)
      override def getTransferData(flavor: DataFlavor): Object = list
    }
    SwingUtilities.invokeAndWait { () =>
      val window = new JWindow
      window.setAlwaysOnTop(true)
      window.setBounds(0, 0, 60, 60)
      window.getContentPane.nn.setBackground(Color.ORANGE)
      DragSource.getDefaultDragSource.nn.createDefaultDragGestureRecognizer(window, DnDConstants.ACTION_COPY, gesture =>
        gesture.startDrag(null, files, new DragSourceAdapter {
          override def dragEnter(event: DragSourceDragEvent): Unit = isLetIn.countDown()

          // `getDropSuccess` is worth nothing here: GLFW answers with the count of bytes, of which only the last bit is looked at
          override def dragDropEnd(event: DragSourceDropEvent): Unit = isOver.countDown()
        }))
      window.setVisible(true)
    }
    val robot = new Robot
    robot.setAutoDelay(20)
    robot.waitForIdle()
    val from = new Point(30, 30)
    robot.mouseMove(from.x, from.y)
    robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
    for (i <- 1 to 20) robot.mouseMove(from.x + (x - from.x) * i / 20, from.y + (y - from.y) * i / 20)
    // what the window has not answered yet it does not get
    val isWelcome = isLetIn.await(20, TimeUnit.SECONDS)
    robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
    System.exit(if (isWelcome && isOver.await(20, TimeUnit.SECONDS)) 0 else 1)
  }
}
