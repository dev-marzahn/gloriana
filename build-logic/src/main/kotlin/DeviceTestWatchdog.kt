import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import org.gradle.api.Action
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.build.event.BuildEventsListenerRegistry
import org.gradle.tooling.events.FinishEvent
import org.gradle.tooling.events.OperationCompletionListener
import org.gradle.tooling.events.task.TaskFinishEvent

internal const val DEFAULT_DEVICE_TEST_WATCHDOG_SECONDS = 600L
internal const val WATCHDOG_GRACE_SECONDS = 60L
internal const val WATCHDOG_SECONDS_PROPERTY = "gloriana.deviceTestWatchdogSeconds"
internal const val WATCHDOG_ADB_PROPERTY = "gloriana.deviceTestWatchdogAdb"

internal interface ScheduledHandle {
  fun cancel(mayInterruptIfRunning: Boolean): Boolean
}

internal fun interface WatchdogScheduler {
  fun schedule(delaySeconds: Long, action: () -> Unit): ScheduledHandle
}

internal class ExecutorWatchdogScheduler : WatchdogScheduler, AutoCloseable {
  private val executor = Executors.newSingleThreadScheduledExecutor { runnable ->
    Thread(runnable, "device-test-watchdog").apply { isDaemon = true }
  }

  override fun schedule(delaySeconds: Long, action: () -> Unit): ScheduledHandle {
    val future = executor.schedule(action, delaySeconds, TimeUnit.SECONDS)
    return object : ScheduledHandle {
      override fun cancel(mayInterruptIfRunning: Boolean): Boolean = future.cancel(mayInterruptIfRunning)
    }
  }

  override fun close() {
    executor.shutdownNow()
  }
}

internal data class WatchdogTaskConfig(
  val timeoutSeconds: Long,
  val adbExecutable: String,
  val preferredSerial: String?,
  val targetPackages: List<String>,
)

internal class DeviceTestWatchdogController(
  private val scheduler: WatchdogScheduler,
  private val runner: DeviceCommandRunner = ProcessDeviceCommandRunner,
  private val clock: MonotonicClock = SystemMonotonicClock,
  private val collectionDeadlineMs: Long = DEFAULT_COLLECTION_DEADLINE_MS,
  private val stopDeadlineMs: Long = DEFAULT_STOP_DEADLINE_MS,
) {
  private enum class Phase {
    ACTIVE,
    COLLECTING,
    STOPPING,
    COMPLETED,
  }

  private sealed interface CancelAction {
    data object None : CancelAction
    data class Cancel(val handle: ScheduledHandle?, val mayInterrupt: Boolean) : CancelAction
    data class InterruptAndAwait(val handle: ScheduledHandle?) : CancelAction
  }

  private class TaskEntry {
    val lock = Any()
    var phase = Phase.ACTIVE
    var handle: ScheduledHandle? = null
    var expiryThread: Thread? = null
    var triggered = false
    @Volatile
    var cancelled = false
    val runFinished = CountDownLatch(1)

    fun transitionToCancelled(caller: Thread): CancelAction = synchronized(lock) {
      cancelled = true
      when (phase) {
        Phase.ACTIVE -> {
          phase = Phase.COMPLETED
          runFinished.countDown()
          CancelAction.Cancel(handle, mayInterrupt = false)
        }
        Phase.COLLECTING -> {
          phase = Phase.COMPLETED
          if (caller === expiryThread) {
            CancelAction.Cancel(handle, mayInterrupt = true)
          } else {
            CancelAction.InterruptAndAwait(handle)
          }
        }
        Phase.STOPPING -> {
          if (caller === expiryThread) {
            CancelAction.Cancel(handle, mayInterrupt = true)
          } else {
            CancelAction.InterruptAndAwait(handle)
          }
        }
        Phase.COMPLETED -> CancelAction.None
      }
    }
  }

  private val entries = ConcurrentHashMap<String, TaskEntry>()

  fun arm(
    taskPath: String,
    config: WatchdogTaskConfig,
    emit: (String) -> Unit,
  ) {
    if (config.timeoutSeconds <= 0L) {
      return
    }
    disarm(taskPath)

    val entry = TaskEntry()
    entries[taskPath] = entry

    val handle = scheduler.schedule(config.timeoutSeconds) {
      runOnExpiry(taskPath, entry, config, emit)
    }
    synchronized(entry.lock) {
      if (entry.phase == Phase.COMPLETED) {
        handle.cancel(false)
      } else {
        entry.handle = handle
      }
    }
  }

  fun disarm(taskPath: String) {
    val entry = entries.remove(taskPath) ?: return
    cancelEntry(entry)
  }

  fun finishAndConsumeTriggered(taskPath: String): Boolean {
    val entry = entries.remove(taskPath) ?: return false
    cancelEntry(entry)
    return synchronized(entry.lock) { entry.triggered }
  }

  fun closeAll() {
    val snapshot = entries.values.toList()
    entries.clear()
    for (entry in snapshot) {
      cancelEntry(entry)
    }
  }

  private fun cancelEntry(entry: TaskEntry) {
    when (val action = entry.transitionToCancelled(Thread.currentThread())) {
      CancelAction.None -> Unit
      is CancelAction.Cancel -> action.handle?.cancel(action.mayInterrupt)
      is CancelAction.InterruptAndAwait -> {
        action.handle?.cancel(true)
        runCatching { entry.runFinished.await() }
      }
    }
  }

  private fun runOnExpiry(
    taskPath: String,
    entry: TaskEntry,
    config: WatchdogTaskConfig,
    emit: (String) -> Unit,
  ) {
    val started = synchronized(entry.lock) {
      if (entry.phase != Phase.ACTIVE || entry.cancelled) {
        false
      } else {
        entry.phase = Phase.COLLECTING
        entry.expiryThread = Thread.currentThread()
        true
      }
    }
    if (!started) {
      return
    }

    try {
      val collector = DeviceTestDiagnosticsCollector(
        runner = runner,
        adbExecutable = config.adbExecutable,
        preferredSerial = config.preferredSerial,
        targetPackages = config.targetPackages,
        clock = clock,
        collectionDeadlineMs = collectionDeadlineMs,
        stopDeadlineMs = stopDeadlineMs,
      )
      runCatching {
        collector.collectAndStopTargets(
          taskPath = taskPath,
          timeoutSeconds = config.timeoutSeconds,
          isCancelled = { entry.cancelled },
          onBeforeForceStop = {
            synchronized(entry.lock) {
              if (entry.phase != Phase.COLLECTING || entry.cancelled) {
                false
              } else {
                entry.phase = Phase.STOPPING
                entry.triggered = true
                true
              }
            }
          },
          emit = emit,
        )
      }.onFailure { error ->
        if (!entry.cancelled) {
          val errorName = error::class.java.simpleName.ifEmpty { "WatchdogFailure" }
          emit("Device test watchdog: diagnostics failed ($errorName)")
        }
      }
    } finally {
      synchronized(entry.lock) {
        entry.phase = Phase.COMPLETED
        entry.expiryThread = null
      }
      entry.runFinished.countDown()
    }
  }
}

abstract class DeviceTestWatchdogService :
  BuildService<BuildServiceParameters.None>,
  OperationCompletionListener,
  AutoCloseable {

  private val scheduler = ExecutorWatchdogScheduler()
  private val controller = DeviceTestWatchdogController(scheduler = scheduler)

  internal fun arm(
    taskPath: String,
    config: WatchdogTaskConfig,
    emit: (String) -> Unit,
  ) {
    controller.arm(taskPath, config, emit)
  }

  internal fun finishAndConsumeTriggered(taskPath: String): Boolean =
    controller.finishAndConsumeTriggered(taskPath)

  override fun onFinish(event: FinishEvent) {
    if (event is TaskFinishEvent) {
      controller.disarm(event.descriptor.taskPath)
    }
  }

  override fun close() {
    controller.closeAll()
    scheduler.close()
  }
}

internal abstract class WatchdogRegistrar @Inject constructor(
  private val buildEventsListenerRegistry: BuildEventsListenerRegistry,
) {
  fun register(service: Provider<DeviceTestWatchdogService>) {
    buildEventsListenerRegistry.onTaskCompletion(service)
  }
}

internal class ArmDeviceTestWatchdogAction(
  private val service: Provider<DeviceTestWatchdogService>,
  private val timeoutSeconds: Provider<Long>,
  private val adbExecutable: Provider<String>,
  private val preferredSerial: Provider<String>,
  private val targetPackages: Provider<List<String>>,
) : Action<Task> {
  override fun execute(task: Task) {
    val logger = task.logger
    service.get().arm(
      taskPath = task.path,
      config = WatchdogTaskConfig(
        timeoutSeconds = timeoutSeconds.get(),
        adbExecutable = adbExecutable.get(),
        preferredSerial = preferredSerial.orNull?.takeIf(String::isNotBlank),
        targetPackages = targetPackages.get(),
      ),
      emit = logger::lifecycle,
    )
  }
}

internal class VerifyDeviceTestWatchdogAction(
  private val service: Provider<DeviceTestWatchdogService>,
  private val timeoutSeconds: Provider<Long>,
) : Action<Task> {
  override fun execute(task: Task) {
    if (service.get().finishAndConsumeTriggered(task.path)) {
      throw GradleException("Device test watchdog timed out after ${timeoutSeconds.get()}s for ${task.path}")
    }
  }
}

internal fun Project.configureDeviceTestWatchdog(
  taskName: String,
  targetPackages: Provider<List<String>>,
  adbExecutable: Provider<String>,
) {
  val watchdogService = gradle.sharedServices.registerIfAbsent(
    "deviceTestWatchdog:$path",
    DeviceTestWatchdogService::class.java,
  ) {}
  objects.newInstance(WatchdogRegistrar::class.java).register(watchdogService)

  val timeoutSeconds = providers.gradleProperty(WATCHDOG_SECONDS_PROPERTY)
    .map { raw ->
      val parsed = raw.trim().toLongOrNull()
      require(parsed != null && parsed >= 0L) {
        "$WATCHDOG_SECONDS_PROPERTY must be a non-negative integer, got '$raw'"
      }
      parsed
    }
    .orElse(DEFAULT_DEVICE_TEST_WATCHDOG_SECONDS)

  val resolvedAdbExecutable = providers.gradleProperty(WATCHDOG_ADB_PROPERTY)
    .orElse(adbExecutable)
    .orElse("adb")
  val preferredSerial = providers.environmentVariable("ANDROID_SERIAL")

  tasks.matching { it.name == taskName }.configureEach {
    usesService(watchdogService)
    val configuredSeconds = timeoutSeconds.get()
    if (configuredSeconds > 0L) {
      timeout.set(Duration.ofSeconds(configuredSeconds + WATCHDOG_GRACE_SECONDS))
    }
    doFirst(
      ArmDeviceTestWatchdogAction(
        service = watchdogService,
        timeoutSeconds = timeoutSeconds,
        adbExecutable = resolvedAdbExecutable,
        preferredSerial = preferredSerial,
        targetPackages = targetPackages,
      ),
    )
    doLast(
      VerifyDeviceTestWatchdogAction(
        service = watchdogService,
        timeoutSeconds = timeoutSeconds,
      ),
    )
  }
}
