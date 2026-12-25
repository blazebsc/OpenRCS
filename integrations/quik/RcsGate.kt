/*
 * Copyright (C) 2026 OpenRCS contributors
 *
 * This file is part of the OpenRCS QUIK integration, intended to live in the
 * QUIK tree (data module). It calls QUIK and OpenRCS SDK APIs and is therefore
 * distributed under the same terms as QUIK: GNU General Public License v3.0
 * or later. See QUIK's LICENSE. (Project-wide licence is GPL-3.0-only
 * since 2026-12-24; this note originally guarded an Apache core.)
 */
package dev.octoshrimpy.quik.repository

import dev.octoshrimpy.quik.model.Message
import org.openrcs.model.MessageStatus
import org.openrcs.model.MessagingResult
import org.openrcs.model.Participant
import org.openrcs.model.Transport
import org.openrcs.sdk.RcsClient
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decides whether an outbound QUIK message goes over RCS or falls through to
 * QUIK's SMS/MMS path. Conservative by design: group sends, MMS, delayed
 * sends and anything without a *confirmed* RCS capability fall through.
 * A null/absent RcsClient disables RCS entirely (original behaviour).
 */
@Singleton
class RcsGate @Inject constructor(
    // Concrete impl, not the interface: the interface may be decorated by
    // RcsMessageRepository, which itself depends on this gate (no cycles).
    private val repository: MessageRepositoryImpl,
    private val rcsClient: RcsClient?,
) {

    /**
     * Returns true when RCS took the message (caller must skip the SMS path),
     * false to fall through. Never throws.
     */
    fun trySendRcs(message: Message): Boolean {
        val client = rcsClient ?: return false
        if (message.sendAsGroup || !message.isSms() || message.body.isBlank()) {
            return false
        }
        val address = message.address
        if (address.isBlank()) {
            return false
        }
        val caps = try {
            client.capabilities(address).get(10, java.util.concurrent.TimeUnit.SECONDS)
        } catch (e: Exception) {
            Timber.w(e, "RCS capability check failed, falling back to SMS")
            return false
        }
        if (caps == null || !caps.rcsAvailable()) {
            return false
        }
        repository.markSending(message.id)
        val sdkMessage = org.openrcs.model.Message(
            UUID.randomUUID().toString(),
            message.threadId.toString(),
            Participant(address, null),
            message.body,
            System.currentTimeMillis(),
            Transport.RCS,
            MessageStatus.QUEUED,
            null,
        )
        client.send(sdkMessage).whenComplete { result, error ->
            if (result is MessagingResult.Success) {
                repository.markSent(message.id)
            } else {
                val code = (result as? MessagingResult.Failure)?.error()?.code() ?: 0
                repository.markFailed(message.id, code)
                Timber.w("RCS send failed: $result $error")
            }
        }
        return true
    }
}
