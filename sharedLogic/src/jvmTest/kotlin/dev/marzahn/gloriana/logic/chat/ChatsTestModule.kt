package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.storage.SummaryLeftOutEvents
import org.koin.dsl.module

internal val chatsTestModule = module {
  includes(chatsModule)
  single<SummaryLeftOutEvents> { SummaryLeftOutEvents.None }
  single<MessageReceiveTransform> { MessageReceiveTransform.Identity }
  single<MessageEditTransform> { MessageEditTransform.Identity }
}
