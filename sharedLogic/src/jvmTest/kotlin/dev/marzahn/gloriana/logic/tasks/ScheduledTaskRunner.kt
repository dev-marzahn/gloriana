package dev.marzahn.gloriana.logic.tasks

import dev.marzahn.gloriana.logic.app.ApplicationScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope

internal fun TestScope.scheduledTaskRunner(keepAlive: KeepAlive): TaskRunner =
  TaskRunner(ApplicationScope(StandardTestDispatcher(testScheduler)) { throw AssertionError(it) }, keepAlive)
