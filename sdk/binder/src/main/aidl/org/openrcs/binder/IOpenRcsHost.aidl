// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.binder;

import org.openrcs.binder.IOpenRcsListener;
import android.os.Bundle;
import java.util.List;

/**
 * Binder interface of the OpenRCS host (v1). Primitives/String/byte[]
 * only — model types stay behind the SDK, never on the wire.
 * send* return the caller-visible message id immediately; the
 * outcome arrives via IOpenRcsListener.onSendStatus.
 */
interface IOpenRcsHost {
    int getApiVersion();
    String[] getTransports();
    String getBackendDetail();
    String sendText(int subscriptionId, String conversationId, String to, String body);
    String sendMultimedia(int subscriptionId, String conversationId, String to, String text,
            in byte[] attachmentBytes, String mimeType, String fileName);
    String sendMultimediaGroup(int subscriptionId, String conversationId, in String[] recipients,
            String text, in byte[] attachmentBytes, String mimeType, String fileName);
    void registerListener(IOpenRcsListener listener);
    void unregisterListener(IOpenRcsListener listener);
    // History (provider-backed, read-only). Conversation Bundle keys:
    // id (thread id), address, snippet, date_ms.
    // Message Bundle keys: id ("sms:<id>"/"mms:<id>"), thread_id,
    // date_ms, body, address, box, transport ("SMS"/"MMS"), sub_id.
    List<Bundle> listConversations();
    List<Bundle> listMessages(String threadId);
}
