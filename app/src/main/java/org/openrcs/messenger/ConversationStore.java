// SPDX-License-Identifier: Apache-2.0
package org.openrcs.messenger;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.net.Uri;
import android.provider.Telephony;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads conversations and messages from the system telephony provider — the
 * single source of truth for SMS/MMS. No second copy is stored.
 */
public final class ConversationStore {

    public static final class ConversationRow {
        public final long threadId;
        public final String snippet;
        public final long dateMillis;
        public final int messageCount;

        ConversationRow(long threadId, String snippet, long dateMillis, int messageCount) {
            this.threadId = threadId;
            this.snippet = snippet;
            this.dateMillis = dateMillis;
            this.messageCount = messageCount;
        }
    }

    public static final class MessageRow {
        public final long id;
        public final String address;
        public final String body;
        public final long dateMillis;
        /** Telephony type: 1 = inbox, 2 = sent, 3 = draft, 4 = outbox, 5 = failed. */
        public final int type;

        MessageRow(long id, String address, String body, long dateMillis, int type) {
            this.id = id;
            this.address = address;
            this.body = body;
            this.dateMillis = dateMillis;
            this.type = type;
        }

        public boolean outgoing() {
            return type == 2 || type == 4 || type == 5;
        }
    }

    private final ContentResolver resolver;

    public ConversationStore(ContentResolver resolver) {
        this.resolver = resolver;
    }

    public List<ConversationRow> conversations() {
        List<ConversationRow> out = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = resolver.query(Telephony.Threads.CONTENT_URI,
                    new String[]{Telephony.Threads._ID, Telephony.Threads.SNIPPET,
                            Telephony.Threads.DATE, Telephony.Threads.MESSAGE_COUNT},
                    null, null, Telephony.Threads.DATE + " DESC");
            if (cursor == null) {
                return out;
            }
            int idCol = cursor.getColumnIndexOrThrow(Telephony.Threads._ID);
            int snippetCol = cursor.getColumnIndexOrThrow(Telephony.Threads.SNIPPET);
            int dateCol = cursor.getColumnIndexOrThrow(Telephony.Threads.DATE);
            int countCol = cursor.getColumnIndexOrThrow(Telephony.Threads.MESSAGE_COUNT);
            while (cursor.moveToNext()) {
                out.add(new ConversationRow(cursor.getLong(idCol),
                        cursor.getString(snippetCol), cursor.getLong(dateCol),
                        cursor.getInt(countCol)));
            }
        } catch (SecurityException ignored) {
            // Role/permission missing: caller shows the role banner instead.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return out;
    }

    public List<MessageRow> messages(long threadId) {
        List<MessageRow> out = new ArrayList<>();
        Uri uri = ContentUris.withAppendedId(Uri.parse("content://mms-sms/conversations/"), threadId);
        Cursor cursor = null;
        try {
            cursor = resolver.query(uri,
                    new String[]{"_id", "address", "body", "date", "type", "msg_box"},
                    null, null, "date ASC");
            if (cursor == null) {
                return out;
            }
            int idCol = cursor.getColumnIndexOrThrow("_id");
            int addressCol = cursor.getColumnIndex("address");
            int bodyCol = cursor.getColumnIndex("body");
            int dateCol = cursor.getColumnIndexOrThrow("date");
            int typeCol = cursor.getColumnIndex("type");
            int boxCol = cursor.getColumnIndex("msg_box");
            while (cursor.moveToNext()) {
                // SMS rows use `type`, MMS rows use `msg_box`; normalize to SMS semantics.
                int type = typeCol >= 0 && !cursor.isNull(typeCol) ? cursor.getInt(typeCol) : 1;
                if (boxCol >= 0 && !cursor.isNull(boxCol)) {
                    int box = cursor.getInt(boxCol);
                    type = box == 2 ? 2 : 1; // sent vs inbox; drafts/outbox stay inbound-styled
                }
                String body = bodyCol >= 0 ? cursor.getString(bodyCol) : null;
                String address = addressCol >= 0 ? cursor.getString(addressCol) : null;
                out.add(new MessageRow(cursor.getLong(idCol), address, body,
                        cursor.getLong(dateCol), type));
            }
        } catch (SecurityException ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return out;
    }

    /** First recipient address of a thread, for replies. Null when unknown. */
    public String threadAddress(long threadId) {
        List<MessageRow> rows = messages(threadId);
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (rows.get(i).address != null) {
                return rows.get(i).address;
            }
        }
        return null;
    }
}
