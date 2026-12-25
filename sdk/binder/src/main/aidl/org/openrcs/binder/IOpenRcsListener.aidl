// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.binder;

/** Host -> client events. Status/transport/error travel as enum names (String). */
interface IOpenRcsListener {
    void onTextReceived(int subscriptionId, String sender, String body, long timestampMillis);
    void onMultimediaReceived(int subscriptionId, String sender, String body, long timestampMillis, String mmsId);
    void onSendStatus(String messageId, String status, String transport, String error, String detail);
}
