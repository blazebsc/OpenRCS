// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.binder;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;

import org.openrcs.sdk.ReceivedText;

/**
 * Client SDK for the OpenRCS host process (v1, Java).
 * Binds to org.openrcs.messenger.HostService; caller apps must hold
 * the host's signature permission (same signing certificate).
 * Callbacks are simplified from IOpenRcsListener into typed values;
 * send outcomes arrive as onSendStatus(messageId, statusName,
 * transportName, errorNameOrNull, detail).
 *
 * ponytail: Java/callback client now — Kotlin Flow wrapper when a
 * Kotlin consumer (Fossify fork) needs it; the Binder seam is the
 * stable part, the client language is not.
 */
public final class HostMessagingClient {

    public static final String HOST_PACKAGE = "org.openrcs.messenger";
    public static final String HOST_SERVICE_CLASS = "org.openrcs.messenger.HostService";
    public static final String ACTION_BIND_HOST = "org.openrcs.BIND_HOST";
    public static final int API_VERSION = 3;

    public interface Listener {
        void onTextReceived(ReceivedText text);

        /** Inbound MMS surfaced from the provider. Default falls back to text. */
        default void onMultimediaReceived(ReceivedText text, String mmsId) {
            onTextReceived(text);
        }
        void onSendStatus(String messageId, String status, String transport,
                String error, String detail);
        void onDisconnected();
    }

    public interface ConnectCallback {
        void onConnected(HostMessagingClient client);
        void onFailed(String reason);
    }

    private static final String TAG = "OpenRcsBinderClient";

    private final Context context;
    private final Listener listener;
    private IOpenRcsHost host;
    private boolean bound;

    private final IOpenRcsListener.Stub binderListener = new IOpenRcsListener.Stub() {
        @Override
        public void onTextReceived(int subscriptionId, String sender, String body,
                long timestampMillis) {
            if (listener != null && sender != null && body != null) {
                listener.onTextReceived(new ReceivedText(subscriptionId, sender, body, timestampMillis));
            }
        }

        @Override
        public void onMultimediaReceived(int subscriptionId, String sender, String body,
                long timestampMillis, String mmsId) {
            if (listener != null && sender != null && body != null) {
                listener.onMultimediaReceived(
                        new ReceivedText(subscriptionId, sender, body, timestampMillis), mmsId);
            }
        }

        @Override
        public void onSendStatus(String messageId, String status, String transport,
                String error, String detail) {
            if (listener != null) {
                listener.onSendStatus(messageId, status, transport, error, detail);
            }
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            host = IOpenRcsHost.Stub.asInterface(service);
            bound = true;
            try {
                if (host != null) {
                    host.registerListener(binderListener);
                }
            } catch (RemoteException | RuntimeException e) {
                // Includes SecurityException when the host denies
                // consent (signature ok, package not consented).
                Log.w(TAG, "registerListener failed", e);
                bound = false;
                if (connectCallback != null) {
                    connectCallback.onFailed("host denied access: " + e.getMessage());
                    connectCallback = null;
                }
                return;
            }
            if (connectCallback != null) {
                connectCallback.onConnected(HostMessagingClient.this);
                connectCallback = null;
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            host = null;
            bound = false;
            if (listener != null) {
                listener.onDisconnected();
            }
        }
    };

    private ConnectCallback connectCallback;

    public HostMessagingClient(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public void connect(ConnectCallback callback) {
        connectCallback = callback;
        Intent intent = new Intent(ACTION_BIND_HOST)
                .setComponent(new ComponentName(HOST_PACKAGE, HOST_SERVICE_CLASS));
        boolean ok;
        try {
            ok = context.bindService(intent, connection, Context.BIND_AUTO_CREATE);
        } catch (SecurityException e) {
            // Signature-permission denial (differently-signed caller).
            connectCallback = null;
            if (callback != null) {
                callback.onFailed("bind denied: " + e.getMessage());
            }
            return;
        }
        if (!ok && callback != null) {
            connectCallback = null;
            callback.onFailed("bindService returned false (host not installed?)");
        }
    }

    public void close() {
        try {
            if (host != null) {
                host.unregisterListener(binderListener);
            }
        } catch (RemoteException ignored) {
            // host already gone
        }
        if (bound) {
            context.unbindService(connection);
            bound = false;
        }
        host = null;
    }

    public boolean isConnected() {
        return host != null;
    }

    private IOpenRcsHost requireHost() {
        if (host == null) {
            throw new IllegalStateException("not connected to OpenRCS host");
        }
        return host;
    }

    public int getApiVersion() throws RemoteException {
        return requireHost().getApiVersion();
    }

    public String[] getTransports() throws RemoteException {
        return requireHost().getTransports();
    }

    public String getBackendDetail() throws RemoteException {
        return requireHost().getBackendDetail();
    }

    /** Returns the message id; outcome arrives via Listener.onSendStatus. */
    public String sendText(int subscriptionId, String conversationId, String to, String body)
            throws RemoteException {
        return requireHost().sendText(subscriptionId, conversationId, to, body);
    }

    /** Provider-backed history. Keys documented on IOpenRcsHost. */
    public java.util.List<android.os.Bundle> listConversations() throws RemoteException {
        return requireHost().listConversations();
    }

    public java.util.List<android.os.Bundle> listMessages(String threadId) throws RemoteException {
        return requireHost().listMessages(threadId);
    }

    /** Group SMS fan-out. Returns per-recipient message ids; outcomes via listener. */
    public java.util.List<String> sendTextGroup(int subscriptionId, String conversationId,
            String[] recipients, String body) throws RemoteException {
        return requireHost().sendTextGroup(subscriptionId, conversationId, recipients, body);
    }

    /** Group MMS. Returns the message id; outcome via listener. */
    public String sendMultimediaGroup(int subscriptionId, String conversationId,
            String[] recipients, String text, byte[] attachmentBytes,
            String mimeType, String fileName) throws RemoteException {
        return requireHost().sendMultimediaGroup(subscriptionId, conversationId, recipients,
                text, attachmentBytes, mimeType, fileName);
    }

    /** Returns the message id; attachmentBytes may be null for text-only MMS. */
    public String sendMultimedia(int subscriptionId, String conversationId, String to,
            String text, byte[] attachmentBytes, String mimeType, String fileName)
            throws RemoteException {
        return requireHost().sendMultimedia(subscriptionId, conversationId, to, text,
                attachmentBytes, mimeType, fileName);
    }
}
