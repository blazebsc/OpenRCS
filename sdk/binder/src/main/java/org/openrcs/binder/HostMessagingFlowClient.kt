// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.binder

import android.content.Context
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.openrcs.sdk.ReceivedText
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Events from the host process. Status/transport/error are enum names. */
sealed interface HostEvent {
    data class TextReceived(val text: ReceivedText) : HostEvent
    data class MultimediaReceived(val text: ReceivedText, val mmsId: String) : HostEvent
    data class SendStatus(
        val messageId: String,
        val status: String,
        val transport: String?,
        val error: String?,
        val detail: String?,
    ) : HostEvent

    data object Disconnected : HostEvent
}

data class ConversationSummary(
    val id: String,
    val address: String?,
    val snippet: String?,
    val dateMs: Long,
)

data class MessageSummary(
    val id: String,
    val threadId: String?,
    val dateMs: Long,
    val body: String?,
    val address: String?,
    val box: Int,
    val transport: String?,
    val subId: Int,
)

/**
 * Kotlin/Flow facade over [HostMessagingClient] (the stable Binder
 * seam). Thin by design: binder calls of the Java client are
 * blocking, so they run on Dispatchers.IO; events are an
 * unlimited channel exposed as a Flow. Typical use:
 *
 *   val client = HostMessagingFlowClient(context)
 *   client.connect()
 *   client.events.collect { event -> ... }
 *   val id = client.sendText(-1, "", "+6421...", "Hello!")
 */
class HostMessagingFlowClient(context: Context) {

    private val channel = Channel<HostEvent>(Channel.UNLIMITED)

    private val javaClient = HostMessagingClient(context.applicationContext, object : HostMessagingClient.Listener {
        override fun onTextReceived(text: ReceivedText) {
            channel.trySend(HostEvent.TextReceived(text))
        }

        override fun onMultimediaReceived(text: ReceivedText, mmsId: String) {
            channel.trySend(HostEvent.MultimediaReceived(text, mmsId))
        }

        override fun onSendStatus(
            messageId: String,
            status: String,
            transport: String?,
            error: String?,
            detail: String?,
        ) {
            channel.trySend(HostEvent.SendStatus(messageId, status, transport, error, detail))
        }

        override fun onDisconnected() {
            channel.trySend(HostEvent.Disconnected)
        }
    })

    /** Inbound + send-status events for the lifetime of this client. */
    val events: Flow<HostEvent> = channel.receiveAsFlow()

    /** Binds to the host; throws SecurityException on denial, IllegalStateException if host missing. */
    suspend fun connect() = suspendCancellableCoroutine<Unit> { cont ->
        javaClient.connect(object : HostMessagingClient.ConnectCallback {
            override fun onConnected(client: HostMessagingClient) {
                if (cont.isActive) cont.resume(Unit)
            }

            override fun onFailed(reason: String) {
                if (cont.isActive) cont.resumeWithException(SecurityException(reason))
            }
        })
        cont.invokeOnCancellation { close() }
    }

    suspend fun sendText(subscriptionId: Int, conversationId: String, to: String, body: String): String =
        withContext(Dispatchers.IO) { javaClient.sendText(subscriptionId, conversationId, to, body) }

    suspend fun sendMultimedia(
        subscriptionId: Int,
        conversationId: String,
        to: String,
        text: String,
        attachmentBytes: ByteArray?,
        mimeType: String?,
        fileName: String?,
    ): String = withContext(Dispatchers.IO) {
        javaClient.sendMultimedia(subscriptionId, conversationId, to, text, attachmentBytes, mimeType, fileName)
    }

    suspend fun sendMultimediaGroup(
        subscriptionId: Int,
        conversationId: String,
        recipients: List<String>,
        text: String,
        attachmentBytes: ByteArray?,
        mimeType: String?,
        fileName: String?,
    ): String = withContext(Dispatchers.IO) {
        javaClient.sendMultimediaGroup(
            subscriptionId, conversationId, recipients.toTypedArray(), text, attachmentBytes, mimeType, fileName
        )
    }

    /** Group SMS fan-out; returns per-recipient message ids. */
    suspend fun sendTextGroup(
        subscriptionId: Int,
        conversationId: String,
        recipients: List<String>,
        body: String,
    ): List<String> = withContext(Dispatchers.IO) {
        javaClient.sendTextGroup(subscriptionId, conversationId, recipients.toTypedArray(), body)
    }

    suspend fun listConversations(): List<ConversationSummary> =
        withContext(Dispatchers.IO) { javaClient.listConversations().map { it.toConversationSummary() } }

    suspend fun listMessages(threadId: String): List<MessageSummary> =
        withContext(Dispatchers.IO) { javaClient.listMessages(threadId).map { it.toMessageSummary() } }

    suspend fun transports(): List<String> =
        withContext(Dispatchers.IO) { javaClient.transports.toList() }

    fun close() {
        javaClient.close()
        channel.close()
    }

    private fun Bundle.toConversationSummary() = ConversationSummary(
        id = getString("id").orEmpty(),
        address = getString("address"),
        snippet = getString("snippet"),
        dateMs = getLong("date_ms"),
    )

    private fun Bundle.toMessageSummary() = MessageSummary(
        id = getString("id").orEmpty(),
        threadId = getString("thread_id"),
        dateMs = getLong("date_ms"),
        body = getString("body"),
        address = getString("address"),
        box = getInt("box"),
        transport = getString("transport"),
        subId = getInt("sub_id"),
    )
}
