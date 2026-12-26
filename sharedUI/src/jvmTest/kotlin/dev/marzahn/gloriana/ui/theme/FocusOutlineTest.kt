package dev.marzahn.gloriana.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val DISTANCE = 3f
private val ControlSize = Size(80f, 40f)

class FocusOutlineTest {
  private fun Shape.outline(size: Size): Outline = createOutline(size, LayoutDirection.Ltr, Density(1f))

  private fun Outline.roundRect(): RoundRect = assertIs<Outline.Rounded>(this).roundRect

  private fun RoundRect.topLeftArcCenter(): Offset =
    Offset(left + topLeftCornerRadius.x, top + topLeftCornerRadius.y)

  private fun RoundRect.bottomRightArcCenter(): Offset =
    Offset(right - bottomRightCornerRadius.x, bottom - bottomRightCornerRadius.y)

  @Test
  fun `the outline of a rounded control turns its corners around the control's own arc centres`() {
    val control = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomEnd = 12.dp, bottomStart = 8.dp)
      .outline(ControlSize)
    val ring = control.grownBy(DISTANCE)

    assertEquals(Rect(-3f, -3f, 83f, 43f), ring.bounds)
    assertEquals(control.roundRect().topLeftArcCenter(), ring.roundRect().topLeftArcCenter())
    assertEquals(control.roundRect().bottomRightArcCenter(), ring.roundRect().bottomRightArcCenter())
  }

  @Test
  fun `the outline of a pill is a larger pill`() {
    val ring = CircleShape.outline(ControlSize).grownBy(DISTANCE).roundRect()

    assertEquals(ring.height / 2, ring.topLeftCornerRadius.y)
  }
}
