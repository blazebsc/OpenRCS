// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.RemoteException;
import android.provider.Telephony;
import android.telephony.SubscriptionManager;
import android.util.Log;

import org.openrcs.binder.IOpenRcsHost;
import org.openrcs.binder.IOpenRcsListener;
import org.openrcs.model.Attachment;
import org.openrcs.model.Message;
import org.openrcs.model.MessageStatus;
import org.openrcs.model.MessagingError;
import org.openrcs.model.MessagingResult;
import org.openrcs.model.Participant;
import org.openrcs.model.Transport;
import org.openrcs.sdk.BackendReport;
import org.openrcs.sdk.ReceivedText;
import org.openrcs.sdk.SmsListener;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Binder host (v1): exposes the in-process SMS/MMS clients to other
 * apps over IOpenRcsHost. Guarded by the signature permission
 * org.openrcs.messenger.BIND_HOST (manifest + per-call check):
 * only same-signed callers connect. Per-app consent allowlist is
 * the next hardening step (see docs/SECURITY.md TODO) — this v1
 * deliberately does not expose provider rows or history.
 *
 * Inbound SMS forwarding: SmsDeliverReceiver dispatches to
 * SmsClient listeners; the forwarder below rebroadcasts to Binder
 * listeners. Send status: caller-built messages go through
 * SmsClient/MmsClient.send(...), whose listener dispatch fires
 * this forwarder exactly once per outcome.
 */
public class HostService extends Service {

    public static final String PERMISSION_BIND_HOST = "org.openrcs.messenger.BIND_HOST";
    private static final String TAG = "OpenRcsHost";

    private final CopyOnWriteArrayList<IOpenRcsListener> listeners = new CopyOnWriteArrayList<>();

    private final SmsListener forwarder = new SmsListener() {
        @Override
        public void onTextReceived(ReceivedText text) {
            for (IOpenRcsListener l : listeners) {
                try {
                    l.onTextReceived(text.subscriptionId(), text.sender(), text.body(),
                            text.timestampMillis());
                } catch (RemoteException e) {
                    Log.w(TAG, "listener died on text event", e);
                    listeners.remove(l);
                }
            }
        }

        @Override
        public void onSendStatus(String messageId, MessageStatus status,
                MessagingResult<Message> result) {
            String transport = null;
            String error = null;
            String detail = null;
            if (result instanceof MessagingResult.Success) {
                transport = ((MessagingResult.Success<Message>) result).transport().name();
            } else if (result instanceof MessagingResult.Failure) {
                MessagingResult.Failure<Message> f = (MessagingResult.Failure<Message>) result;
                error = f.error().name();
                detail = f.detail();
                transport = Transport.UNKNOWN.name();
            }
            for (IOpenRcsListener l : listeners) {
                try {
                    l.onSendStatus(messageId, status.name(), transport, error, detail);
                } catch (RemoteException e) {
                    Log.w(TAG, "listener died on status event", e);
                    listeners.remove(l);
                }
            }
        }
    };

    private final IOpenRcsHost.Stub binder = new IOpenRcsHost.Stub() {
        @Override
        public int getApiVersion() {
            checkCaller();
            return 1;
        }

        @Override
        public String[] getTransports() {
            checkCaller();
            boolean smsRole = SubscriptionManager.getDefaultSmsSubscriptionId()
                    != SubscriptionManager.INVALID_SUBSCRIPTION_ID
                    && isDefaultSmsApp();
            return smsRole ? new String[]{Transport.SMS.name(), Transport.MMS.name()}
                    : new String[0];
        }

        @Override
        public String getBackendDetail() {
            checkCaller();
            BackendReport report = app().backendReport(isDefaultSmsApp());
            return report.rcsDetail();
        }

        @Override
        public String sendText(int subscriptionId, String conversationId, String to, String body) {
            checkCaller();
            String id = UUID.randomUUID().toString();
            Message message = new Message(id, conversationId == null ? "" : conversationId,
                    new Participant(to, null), body == null ? "" : body,
                    System.currentTimeMillis(), Transport.SMS, MessageStatus.QUEUED, null);
            app().smsClient().send(subscriptionId, message);
            return id;
        }

        @Override
        public String sendMultimedia(int subscriptionId, String conversationId, String to,
                String text, byte[] attachmentBytes, String mimeType, String fileName) {
            checkCaller();
            Attachment attachment = null;
            if (attachmentBytes != null && attachmentBytes.length > 0) {
                attachment = writeAttachment(attachmentBytes, mimeType, fileName);
            }
            String id = UUID.randomUUID().toString();
            Message message = new Message(id, conversationId == null ? "" : conversationId,
                    new Participant(to, null), text == null ? "" : text,
                    System.currentTimeMillis(), Transport.MMS, MessageStatus.QUEUED, attachment);
            app().mmsClient().send(subscriptionId, message);
            return id;
        }

        @Override
        public void registerListener(IOpenRcsListener listener) {
            checkCaller();
            if (listener != null && !listeners.contains(listener)) {
                listeners.add(listener);
            }
        }

        @Override
        public void unregisterListener(IOpenRcsListener listener) {
            checkCaller();
            // Binder.clearCallingIdentity not needed: remove by binder equality.
            listeners.remove(listener);
        }
    };

    private OpenRcsApp app() {
        return (OpenRcsApp) getApplication();
    }

    private boolean isDefaultSmsApp() {
        try {
            String pkg = Telephony.Sms.getDefaultSmsPackage(this);
            return getPackageName().equals(pkg);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void checkCaller() {
        // Same-uid (own UI in-process probes) passes.
        int callingUid = Binder.getCallingUid();
        if (callingUid == android.os.Process.myUid()) {
            return;
        }
        // Cross-app gate 1: signature permission (same cert).
        enforceCallingPermission(PERMISSION_BIND_HOST, "OpenRCS host: signature permission required");
        // Cross-app gate 2: consent. System apps bypass (ROM shape:
        // platform-signed priv-app front-ends); ordinary same-signed
        // callers need an explicit per-package grant in the
        // "binder-consent" prefs (debug seeding via run-as; grant
        // UI is a follow-up, see docs/SECURITY.md).
        String[] packages = getPackageManager().getPackagesForUid(callingUid);
        if (packages == null) {
            throw new SecurityException("OpenRCS host: unknown calling uid");
        }
        android.content.SharedPreferences consent =
                getSharedPreferences("binder-consent", MODE_PRIVATE);
        for (String pkg : packages) {
            if (consent.getBoolean(pkg, false)) {
                return;
            }
            try {
                android.content.pm.ApplicationInfo info =
                        getPackageManager().getApplicationInfo(pkg, 0);
                if ((info.flags & (android.content.pm.ApplicationInfo.FLAG_SYSTEM
                        | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0) {
                    return;
                }
            } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
                // keep checking other packages for this uid
            }
        }
        throw new SecurityException(
                "OpenRCS host: calling package not consented: " + java.util.Arrays.toString(packages));
    }

    private Attachment writeAttachment(byte[] bytes, String mimeType, String fileName) {
        String name = fileName == null || fileName.isEmpty() ? "attachment" : fileName;
        String safe = name.replaceAll("[^A-Za-z0-9._-]", "_");
        File dir = new File(getCacheDir(), "binder-attachments");
        dir.mkdirs();
        File out = new File(dir, System.currentTimeMillis() + "_" + safe);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(bytes);
        } catch (IOException e) {
            throw new IllegalStateException("cannot stage attachment", e);
        }
        return new Attachment(android.net.Uri.fromFile(out).toString(),
                mimeType == null ? "application/octet-stream" : mimeType,
                bytes.length, name);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        app().smsClient().addListener(forwarder);
        app().mmsClient().addListener(forwarder);
    }

    @Override
    public void onDestroy() {
        app().smsClient().removeListener(forwarder);
        app().mmsClient().removeListener(forwarder);
        listeners.clear();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }
}
