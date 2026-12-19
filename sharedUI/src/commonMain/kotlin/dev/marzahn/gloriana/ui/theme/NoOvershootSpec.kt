package dev.marzahn.gloriana.ui.theme

import androidx.compose.animation.core.AnimationVector
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.AnimationVector3D
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.VectorizedFiniteAnimationSpec

internal class NoOvershootSpec<T>(private val spec: FiniteAnimationSpec<T>) : FiniteAnimationSpec<T> {
  override fun <V : AnimationVector> vectorize(converter: TwoWayConverter<T, V>): VectorizedFiniteAnimationSpec<V> =
    NoOvershootVectorizedSpec(spec.vectorize(converter))
}

private class NoOvershootVectorizedSpec<V : AnimationVector>(
  private val spec: VectorizedFiniteAnimationSpec<V>,
) : VectorizedFiniteAnimationSpec<V> {
  override fun getValueFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V {
    val free = spec.getValueFromNanos(playTimeNanos, initialValue, targetValue, initialVelocity).components()
    val start = initialValue.components()
    val end = targetValue.components()
    return initialValue.withComponents(FloatArray(free.size) { free[it].coerceBetween(start[it], end[it]) })
  }

  override fun getVelocityFromNanos(playTimeNanos: Long, initialValue: V, targetValue: V, initialVelocity: V): V {
    val free = spec.getValueFromNanos(playTimeNanos, initialValue, targetValue, initialVelocity).components()
    val velocity = spec.getVelocityFromNanos(playTimeNanos, initialValue, targetValue, initialVelocity).components()
    val start = initialValue.components()
    val end = targetValue.components()
    return initialVelocity.withComponents(
      FloatArray(velocity.size) { if (free[it].isBetween(start[it], end[it])) velocity[it] else 0f },
    )
  }

  override fun getDurationNanos(initialValue: V, targetValue: V, initialVelocity: V): Long =
    spec.getDurationNanos(initialValue, targetValue, initialVelocity)
}

private fun Float.coerceBetween(a: Float, b: Float): Float = coerceIn(minOf(a, b), maxOf(a, b))

private fun Float.isBetween(a: Float, b: Float): Boolean = this in minOf(a, b)..maxOf(a, b)

private fun AnimationVector.components(): FloatArray = when (this) {
  is AnimationVector1D -> floatArrayOf(value)
  is AnimationVector2D -> floatArrayOf(v1, v2)
  is AnimationVector3D -> floatArrayOf(v1, v2, v3)
  is AnimationVector4D -> floatArrayOf(v1, v2, v3, v4)
}

@Suppress("UNCHECKED_CAST")
private fun <V : AnimationVector> V.withComponents(values: FloatArray): V {
  val next = values.iterator()
  return when (this) {
    is AnimationVector1D -> AnimationVector1D(next.nextFloat())
    is AnimationVector2D -> AnimationVector2D(next.nextFloat(), next.nextFloat())
    is AnimationVector3D -> AnimationVector3D(next.nextFloat(), next.nextFloat(), next.nextFloat())
    is AnimationVector4D -> AnimationVector4D(next.nextFloat(), next.nextFloat(), next.nextFloat(), next.nextFloat())
  } as V
}
