// SPDX-License-Identifier: GPL-3.0-only
/*
 * Copyright (C) 2026 OpenRCS contributors
 *
 * Part of the OpenRCS QUIK integration (see RcsGate.kt header for licence).
 */
package dev.octoshrimpy.quik.repository

import dev.octoshrimpy.quik.model.Message
import javax.inject.Inject
import javax.inject.Singleton

/**
 * MessageRepository that routes RCS-capable outbound messages through OpenRCS
 * and delegates everything else — including all reads — to QUIK's
 * implementation. No duplicate conversations: RCS sends update the same Realm
 * rows via markSending/markSent/markFailed.
 *
 * Wiring (one line in AppModule):
 *   fun provideMessageRepository(impl: MessageRepositoryImpl, gate: RcsGate): MessageRepository =
 *       RcsMessageRepository(impl, gate)
 * Reverting that line restores stock QUIK behaviour.
 */
@Singleton
class RcsMessageRepository @Inject constructor(
    private val impl: MessageRepository,
    private val gate: RcsGate,
) : MessageRepository by impl {

    override fun sendMessage(message: Message): Collection<Message> {
        if (gate.trySendRcs(message)) {
            return listOf(message)
        }
        return impl.sendMessage(message)
    }
}
