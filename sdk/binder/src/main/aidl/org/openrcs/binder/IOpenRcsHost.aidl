// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.binder;

import org.openrcs.binder.IOpenRcsListener;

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
    void registerListener(IOpenRcsListener listener);
    void unregisterListener(IOpenRcsListener listener);
}
