package dev.marzahn.gloriana.logic.debug

import java.util.concurrent.CopyOnWriteArrayList

class FaultSwitch : Faults {
  var failing: FaultPoint? = null
  val onReaching = mutableMapOf<FaultPoint, () -> Unit>()
  var failure: (FaultPoint) -> Exception = ::FaultInjected
  val reachedPoints: MutableList<FaultPoint> = CopyOnWriteArrayList()

  override fun reached(point: FaultPoint) {
    reachedPoints += point
    onReaching[point]?.invoke()
    if (point == failing) throw failure(point)
  }
}
