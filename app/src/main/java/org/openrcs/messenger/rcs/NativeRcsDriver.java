// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger.rcs;

import org.openrcs.model.ContactCapabilities;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Transport;
import org.openrcs.transport.rcsdirect.ProvisioningDriver;
import org.openrcs.transport.rcsdirect.RcsInbound;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link ProvisioningDriver} over rust-rcs-client via narrow JNI
 * (app/src/main/cpp/rcs_jni.cpp). Loads {@code libopenrcs_rcs_jni.so}, which
 * links the prebuilt {@code librust_rcs_client.so} (see
 * tools-build-native-so.sh). When the library is absent the driver reports
 * unavailable and everything fails honestly — never a fake success.
 */
public final class NativeRcsDriver implements ProvisioningDriver {

    private static boolean loaded;

    static {
        try {
            System.loadLibrary("openrcs_rcs_jni");
            loaded = true;
        } catch (UnsatisfiedLinkError e) {
            loaded = false;
        }
    }

    public static boolean isAvailable() {
        return loaded;
    }

    /** Callbacks invoked from JNI ( Binder threads are Rust Tokio workers). */
    public interface NativeListener {
        void onStateChanged(int state);

        void onRcsMessage(int serviceType, String contactUri, String contentType,
                String contentBody, String imdnMessageId, String date);

        void onConfigProgress(int status);

        void onConfigResult(int status, String imsConfig, String rcsConfig);

        void onSendResult(String token, int status, String reason);
    }

    private volatile RcsInbound inbound;
    private final Map<String, CompletableFuture<Boolean>> configFutures = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<MessagingResult<Message>>> sendFutures =
            new ConcurrentHashMap<>();
    private volatile long handle;

    private final NativeListener listener = new NativeListener() {
        @Override
        public void onStateChanged(int state) {
            RcsInbound in = inbound;
            if (in != null) {
                in.onStateChanged(state);
            }
        }

        @Override
        public void onRcsMessage(int serviceType, String contactUri, String contentType,
                String contentBody, String imdnMessageId, String date) {
            RcsInbound in = inbound;
            if (in != null) {
                in.onMessageReceived(serviceType, contactUri, contentType, contentBody,
                        imdnMessageId, date);
            }
        }

        @Override
        public void onConfigProgress(int status) {
        }

        @Override
        public void onConfigResult(int status, String imsConfig, String rcsConfig) {
            CompletableFuture<Boolean> future = configFutures.remove("config");
            if (future == null) {
                return;
            }
            if (status == 0 && imsConfig != null && rcsConfig != null) {
                nativeSetup(handle, imsConfig, rcsConfig);
                future.complete(true);
            } else {
                future.complete(false);
            }
        }

        @Override
        public void onSendResult(String token, int status, String reason) {
            CompletableFuture<MessagingResult<Message>> future = sendFutures.remove(token);
            if (future == null) {
                return;
            }
            Message message = pendingMessages.remove(token);
            if (status >= 200 && status < 300 && message != null) {
                future.complete(MessagingResult.success(
                        message.withStatus(MessageStatus.SENT), Transport.RCS));
            } else {
                future.complete(MessagingResult.failure(MessagingError.TRANSPORT_FAILURE,
                        "sip " + status + " " + reason));
            }
        }
    };

    private final Map<String, Message> pendingMessages = new ConcurrentHashMap<>();

    @Override
    public void setInbound(RcsInbound inbound) {
        this.inbound = inbound;
    }

    /**
     * Creates the native client. Returns false when the library is absent or
     * creation failed — the caller (DirectRcsClient gate) treats that as
     * unavailable, same as missing system privilege.
     */
    public boolean create(int subId, int mcc, int mnc, String imsi, String imei,
            String msisdn, String dir) {
        if (!loaded) {
            return false;
        }
        try {
            handle = nativeCreate(subId, mcc, mnc, imsi, imei, msisdn, dir, listener);
            return handle != 0;
        } catch (UnsatisfiedLinkError e) {
            return false;
        }
    }

    @Override
    public CompletableFuture<Boolean> provision() {
        CompletableFuture<Boolean> future = new CompletableFuture<>();
        if (!loaded || handle == 0) {
            future.complete(false);
            return future;
        }
        configFutures.put("config", future);
        try {
            nativeStartConfig(handle, listener);
        } catch (UnsatisfiedLinkError e) {
            configFutures.remove("config");
            future.complete(false);
        }
        return future;
    }

    public void inputOtp(String otp) {
        if (loaded && handle != 0) {
            nativeInputOtp(handle, otp);
        }
    }

    @Override
    public CompletableFuture<Boolean> register() {
        if (loaded && handle != 0) {
            try {
                nativeConnect(handle);
                return CompletableFuture.completedFuture(true);
            } catch (UnsatisfiedLinkError e) {
                // fall through
            }
        }
        return CompletableFuture.completedFuture(false);
    }

    public void disconnect() {
        if (loaded && handle != 0) {
            try {
                nativeDisconnect(handle);
            } catch (UnsatisfiedLinkError ignored) {
            }
        }
    }

    @Override
    public CompletableFuture<MessagingResult<Message>> send(Message message) {
        CompletableFuture<MessagingResult<Message>> future = new CompletableFuture<>();
        if (!loaded || handle == 0) {
            future.complete(MessagingResult.failure(MessagingError.NO_BACKEND,
                    "native RCS library absent"));
            return future;
        }
        String token = java.util.UUID.randomUUID().toString();
        pendingMessages.put(token, message);
        sendFutures.put(token, future);
        try {
            nativeSendMessage(handle, message.body(), message.sender().address(),
                    new NativeListener() {
                        @Override
                        public void onStateChanged(int state) {
                        }

                        @Override
                        public void onRcsMessage(int serviceType, String contactUri,
                                String contentType, String contentBody, String imdnMessageId,
                                String date) {
                        }

                        @Override
                        public void onConfigProgress(int status) {
                        }

                        @Override
                        public void onConfigResult(int status, String imsConfig, String rcsConfig) {
                        }

                        @Override
                        public void onSendResult(String ignored, int status, String reason) {
                            listener.onSendResult(token, status, reason);
                        }
                    });
        } catch (UnsatisfiedLinkError e) {
            sendFutures.remove(token);
            pendingMessages.remove(token);
            future.complete(MessagingResult.failure(MessagingError.NO_BACKEND,
                    "native RCS library absent"));
        }
        return future;
    }

    private static native long nativeCreate(int subId, int mcc, int mnc, String imsi,
            String imei, String msisdn, String dir, NativeListener listener);

    private static native void nativeStartConfig(long handle, NativeListener listener);

    private static native void nativeInputOtp(long handle, String otp);

    private static native void nativeSetup(long handle, String imsConfig, String rcsConfig);

    private static native void nativeConnect(long handle);

    private static native void nativeDisconnect(long handle);

    private static native void nativeSendMessage(long handle, String content, String recipient,
            NativeListener listener);
}
