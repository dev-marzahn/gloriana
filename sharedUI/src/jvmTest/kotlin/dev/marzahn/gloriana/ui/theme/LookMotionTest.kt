package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import dev.marzahn.gloriana.logic.testing.HeavyUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import dev.marzahn.elizabeth.ElizabethTokens as Tokens

private const val FRAME_NANOS = 16_000_000L
private const val RETARGET_VELOCITY = 2_000f
private const val COARSER_SETTLE = 10f

@OptIn(ExperimentalTestApi::class)
class LookMotionTest {
  private val motion = defaultLookTokens(LookFonts(FontFamily.Default, FontFamily.Default, FontFamily.Monospace)).motion

  @Test
  fun `the default springs are the Elizabeth Design motion tokens`() {
    assertEquals(
      listOf(
        Tokens.motionSpatialFastDampingRatio to Tokens.motionSpatialFastStiffness,
        Tokens.motionSpatialDefaultDampingRatio to Tokens.motionSpatialDefaultStiffness,
        Tokens.motionSpatialSlowDampingRatio to Tokens.motionSpatialSlowStiffness,
        Tokens.motionEffectsFastDampingRatio to Tokens.motionEffectsFastStiffness,
        Tokens.motionEffectsDefaultDampingRatio to Tokens.motionEffectsDefaultStiffness,
        Tokens.motionEffectsSlowDampingRatio to Tokens.motionEffectsSlowStiffness,
      ),
      allSprings().map { it.dampingRatio to it.stiffness },
    )
  }

  @Test
  fun `an effect retargeted mid-flight with velocity toward the target stops at the target`() {
    val start = AnimationVector1D(90f)
    val end = AnimationVector1D(100f)
    val towardTarget = AnimationVector1D(RETARGET_VELOCITY)
    motion.effects.all().forEach { effect ->
      val free = spring<Float>(effect.dampingRatio, effect.stiffness).vectorize(Float.VectorConverter)
      val held = effect.spec<Float>().vectorize(Float.VectorConverter)
      val frames = 0L..free.getDurationNanos(start, end, towardTarget) step FRAME_NANOS

      assertTrue(frames.any { free.getValueFromNanos(it, start, end, towardTarget).value > 100f })
      assertTrue(frames.all { held.getValueFromNanos(it, start, end, towardTarget).value in 90f..100f })
    }
  }

  @Test
  fun `a coarser settle alpha token ends every fade sooner`() {
    val coarser = motion.copy(settleAlpha = motion.settleAlpha * COARSER_SETTLE)
    val hidden = AnimationVector1D(0f)
    val shown = AnimationVector1D(1f)
    val still = AnimationVector1D(0f)
    listOf<MotionSprings.() -> MotionSpring>({ fast }, { default }, { slow }).forEach { pace ->
      val fine = motion.fade(pace).vectorize(Float.VectorConverter).getDurationNanos(hidden, shown, still)
      val coarse = coarser.fade(pace).vectorize(Float.VectorConverter).getDurationNanos(hidden, shown, still)
      assertTrue(coarse < fine, "a fade on effects.${motion.effects.pace()} ignores the settle alpha")
    }
  }

  @Test
  fun `the Material motion scheme serves the same six springs`() {
    val scheme = motion.scheme
    assertSameMotion(motion.spatial.fast, scheme.fastSpatialSpec())
    assertSameMotion(motion.spatial.default, scheme.defaultSpatialSpec())
    assertSameMotion(motion.spatial.slow, scheme.slowSpatialSpec())
    assertSameMotion(motion.effects.fast, scheme.fastEffectsSpec())
    assertSameMotion(motion.effects.default, scheme.defaultEffectsSpec())
    assertSameMotion(motion.effects.slow, scheme.slowEffectsSpec())
  }

  @HeavyUi
  @Test
  fun `the theme hands Material its motion scheme`() = runComposeUiTest {
    lateinit var scheme: MotionScheme
    lateinit var themeMotion: LookMotion
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        scheme = MaterialTheme.motionScheme
        themeMotion = GlorianaTheme.motion
      }
    }
    runOnIdle { assertSame(themeMotion.scheme, scheme) }
  }

  @Test
  fun `a bouncy spring overshoots where its no-overshoot form stops at the target`() {
    val spring = motion.spatial.fast
    val bouncy = spring.spec<Float>().vectorize(Float.VectorConverter)
    val held = spring.specWithoutOvershoot<Float>().vectorize(Float.VectorConverter)
    val start = AnimationVector1D(0f)
    val end = AnimationVector1D(100f)
    val still = AnimationVector1D(0f)
    val frames = 0L..bouncy.getDurationNanos(start, end, still) step FRAME_NANOS

    assertTrue(frames.any { bouncy.getValueFromNanos(it, start, end, still).value > 100f })
    assertTrue(frames.all { held.getValueFromNanos(it, start, end, still).value in 0f..100f })
    assertEquals(
      bouncy.getDurationNanos(start, end, still),
      held.getDurationNanos(start, end, still),
    )
  }

  private fun MotionSprings.all() = listOf(fast, default, slow)

  private fun allSprings() = motion.spatial.all() + motion.effects.all()

  private fun assertSameMotion(expected: MotionSpring, actual: FiniteAnimationSpec<Float>) {
    val want = expected.spec<Float>().vectorize(Float.VectorConverter)
    val got = actual.vectorize(Float.VectorConverter)
    val start = AnimationVector1D(0f)
    val end = AnimationVector1D(100f)
    val moving = AnimationVector1D(RETARGET_VELOCITY)
    val duration = want.getDurationNanos(start, end, moving)
    assertEquals(duration, got.getDurationNanos(start, end, moving))
    (0L..duration step FRAME_NANOS).forEach { nanos ->
      val wanted = want.getValueFromNanos(nanos, start, end, moving).value
      assertEquals(wanted, got.getValueFromNanos(nanos, start, end, moving).value)
    }
  }
}
