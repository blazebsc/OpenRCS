// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.rcsdirect;

/**
 * Inbound events from a native driver (JNI callbacks). Implementations must
 * call these on whatever thread the native layer uses; the client dispatches
 * to {@link org.openrcs.sdk.RcsListener}s.
 */
public interface RcsInbound {
    void onStateChanged(int nativeState);

    void onMessageReceived(int serviceType, String contactUri, String contentType,
            String contentBody, String imdnMessageId, String date);
}
