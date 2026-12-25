// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sample

import android.os.Bundle
import android.util.Log
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.openrcs.binder.HostEvent
import org.openrcs.binder.HostMessagingFlowClient

/**
 * Kotlin/Flow smoke: connect via HostMessagingFlowClient, list
 * conversations, collect events for a few seconds, log counts only.
 */
class FlowSampleActivity : ComponentActivity() {

    private lateinit var view: TextView
    private var client: HostMessagingFlowClient? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = TextView(this).apply {
            text = "OpenRCS Flow sample\nconnecting…"
            setPadding(32, 32, 32, 32)
        }
        setContentView(view)

        val flowClient = HostMessagingFlowClient(applicationContext)
        client = flowClient
        lifecycleScope.launch {
            launch {
                flowClient.events.collect { event ->
                    val line = when (event) {
                        is HostEvent.TextReceived -> "event text from=${event.text.sender()}"
                        is HostEvent.MultimediaReceived -> "event mms id=${event.mmsId}"
                        is HostEvent.SendStatus -> "event status=${event.status} error=${event.error}"
                        HostEvent.Disconnected -> "event disconnected"
                    }
                    Log.i(TAG, line)
                    view.append("\n$line")
                }
            }
            try {
                flowClient.connect()
                Log.i(TAG, "connected")
                view.append("\nconnected")
                val conversations = flowClient.listConversations()
                Log.i(TAG, "conversations=${conversations.size}")
                view.append("\nconversations=${conversations.size}")
                if (conversations.isNotEmpty()) {
                    val messages = flowClient.listMessages(conversations[0].id)
                    Log.i(TAG, "thread=${conversations[0].id} messages=${messages.size}")
                    view.append("\nthread=${conversations[0].id} messages=${messages.size}")
                }
                delay(4000)
            } catch (e: Exception) {
                Log.i(TAG, "flow failed: $e")
                view.append("\nfailed: $e")
            }
        }
    }

    override fun onDestroy() {
        client?.close()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "OpenRCS-Flow"
    }
}
