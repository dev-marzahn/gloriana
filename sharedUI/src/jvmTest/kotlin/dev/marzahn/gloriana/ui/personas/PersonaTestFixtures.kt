package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.characters.DesktopPickedFile
import dev.marzahn.gloriana.logic.files.PickedFile
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

private const val TEST_IMAGE_SIDE = 8

internal class TempAvatarFiles : AutoCloseable {
  val folder: Path = Files.createTempDirectory("persona-avatar-test")

  fun png(name: String, color: Color): PickedFile {
    val path = folder.resolve(name)
    val image = BufferedImage(TEST_IMAGE_SIDE, TEST_IMAGE_SIDE, BufferedImage.TYPE_INT_RGB)
    for (x in 0 until TEST_IMAGE_SIDE) {
      for (y in 0 until TEST_IMAGE_SIDE) {
        image.setRGB(x, y, color.rgb)
      }
    }
    ImageIO.write(image, "png", path.toFile())
    return DesktopPickedFile(path)
  }

  override fun close() {
    folder.toFile().deleteRecursively()
  }
}
