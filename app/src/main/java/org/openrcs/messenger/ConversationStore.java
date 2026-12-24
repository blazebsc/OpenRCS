// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.database.Cursor;
import android.database.sqlite.SQLiteException;
import android.net.Uri;
import android.provider.Telephony;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads conversations and messages from the system telephony provider — the
 * single source of truth for SMS/MMS. No second copy is stored.
 *
 * Vendor providers rename/drop columns (caught live: Samsung's threads view
 * has no {@code snippet}), so every query degrades instead of crashing:
 * SecurityException/SQLiteException → smaller projection or empty list.
 */
public final class ConversationStore {

    public static final class ConversationRow {
        public final long threadId;
        public final String address;
        public final String snippet;
        public final long dateMillis;
        public final int messageCount;

        ConversationRow(long threadId, String address, String snippet, long dateMillis,
                int messageCount) {
            this.threadId = threadId;
            this.address = address;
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
        // AOSP: Threads._ID is the thread id. Samsung rewrites the query over
        // a union where _id is a *message* id, so prefer thread_id when the
        // provider exposes it; fall back to _ID otherwise.
        List<ConversationRow> rows = queryThreads(
                new String[]{Telephony.Threads._ID, Telephony.Threads.DATE, "thread_id"}, true);
        if (rows == null) {
            rows = queryThreads(
                    new String[]{Telephony.Threads._ID, Telephony.Threads.DATE}, false);
        }
        if (rows != null) {
            out.addAll(rows);
        }
        android.util.Log.d("OpenRCS-Store", "threads=" + out.size());
        return out;
    }

    private List<ConversationRow> queryThreads(String[] projection, boolean wantThreadId) {
        List<ConversationRow> out = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = resolver.query(Telephony.Threads.CONTENT_URI, projection,
                    null, null, Telephony.Threads.DATE + " DESC");
            if (cursor == null) {
                return out;
            }
            int dateCol = cursor.getColumnIndexOrThrow(Telephony.Threads.DATE);
            int threadCol = wantThreadId ? cursor.getColumnIndex("thread_id") : -1;
            int idCol = cursor.getColumnIndexOrThrow(Telephony.Threads._ID);
            while (cursor.moveToNext()) {
                long threadId = threadCol >= 0 ? cursor.getLong(threadCol)
                        : cursor.getLong(idCol);
                // ponytail: one summary query per thread; fine for list sizes, batch if slow.
                out.add(summarize(threadId, cursor.getLong(dateCol)));
            }
        } catch (SecurityException | SQLiteException e) {
            android.util.Log.d("OpenRCS-Store", "threads query failed: " + e);
            return null; // signal fallback
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return out;
    }

    /**
     * One pass over a thread's messages: newest address + newest text body.
     * Falls back to canonical-addresses when message rows carry no address
     * (MMS-heavy threads on some vendors).
     */
    private ConversationRow summarize(long threadId, long dateMillis) {
        List<MessageRow> rows = messages(threadId);
        String address = null;
        String snippet = null;
        for (int i = rows.size() - 1; i >= 0; i--) {
            MessageRow row = rows.get(i);
            if (address == null && row.address != null) {
                address = row.address;
            }
            if (snippet == null && row.body != null) {
                snippet = row.body;
            }
            if (address != null && snippet != null) {
                break;
            }
        }
        if (address == null) {
            address = canonicalAddress(threadId);
        }
        return new ConversationRow(threadId, address, snippet, dateMillis, -1);
    }

    private String canonicalAddress(long threadId) {
        Cursor cursor = null;
        try {
            cursor = resolver.query(Telephony.Threads.CONTENT_URI,
                    new String[]{"recipient_ids"},
                    Telephony.Threads._ID + " = ?",
                    new String[]{String.valueOf(threadId)}, null);
            String ids = cursor != null && cursor.moveToFirst() ? cursor.getString(0) : null;
            if (ids == null || ids.trim().isEmpty()) {
                return null;
            }
            String[] parts = ids.trim().split(" +");
            StringBuilder where = new StringBuilder("_id IN (");
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) {
                    where.append(',');
                }
                where.append('?');
            }
            where.append(')');
            Cursor addr = null;
            try {
                addr = resolver.query(Uri.parse("content://mms-sms/canonical-addresses"),
                        new String[]{"address"}, where.toString(), parts, null);
                if (addr != null && addr.moveToFirst()) {
                    return addr.getString(0);
                }
            } finally {
                if (addr != null) {
                    addr.close();
                }
            }
        } catch (SecurityException | SQLiteException | IllegalArgumentException ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    public List<MessageRow> messages(long threadId) {
        Uri uri = ContentUris.withAppendedId(Uri.parse("content://mms-sms/conversations/"), threadId);
        try {
            List<MessageRow> rows = queryMessages(uri,
                    new String[]{"_id", "address", "body", "date", "type", "msg_box"}, true);
            if (rows != null) {
                android.util.Log.d("OpenRCS-Store", "thread " + threadId + " full rows=" + rows.size());
                if (rows.isEmpty()) {
                    android.util.Log.d("OpenRCS-Store", "thread " + threadId
                            + " smsCount=" + countForUri(Telephony.Sms.CONTENT_URI, threadId)
                            + " mmsCount=" + countForUri(Telephony.Mms.CONTENT_URI, threadId));
                }
                return rows;
            }
        } catch (SecurityException ignored) {
            return new ArrayList<>();
        }
        android.util.Log.d("OpenRCS-Store", "thread " + threadId + " full projection failed, fallback");
        // Vendor schema fallback: minimal projection, all rows inbound-styled.
        try {
            List<MessageRow> rows = queryMessages(uri,
                    new String[]{"_id", "address", "body", "date"}, false);
            if (rows != null) {
                android.util.Log.d("OpenRCS-Store", "thread " + threadId + " fallback rows=" + rows.size());
                return rows;
            }
        } catch (SecurityException | SQLiteException ignored) {
        }
        return new ArrayList<>();
    }

    private List<MessageRow> queryMessages(Uri uri, String[] projection, boolean typed) {
        List<MessageRow> out = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = resolver.query(uri, projection, null, null, "date ASC");
        } catch (SQLiteException e) {
            return null; // signal fallback
        }
        try {
            if (cursor == null) {
                return out;
            }
            int idCol = cursor.getColumnIndexOrThrow("_id");
            int addressCol = cursor.getColumnIndex("address");
            int bodyCol = cursor.getColumnIndex("body");
            int dateCol = cursor.getColumnIndexOrThrow("date");
            int typeCol = typed ? cursor.getColumnIndex("type") : -1;
            int boxCol = typed ? cursor.getColumnIndex("msg_box") : -1;
            while (cursor.moveToNext()) {
                int type = 1;
                if (typeCol >= 0 && !cursor.isNull(typeCol)) {
                    type = cursor.getInt(typeCol);
                } else if (boxCol >= 0 && !cursor.isNull(boxCol)) {
                    type = cursor.getInt(boxCol) == 2 ? 2 : 1;
                }
                String body = bodyCol >= 0 ? cursor.getString(bodyCol) : null;
                String address = addressCol >= 0 ? cursor.getString(addressCol) : null;
                out.add(new MessageRow(cursor.getLong(idCol), address, body,
                        cursor.getLong(dateCol), type));
            }
        } catch (SQLiteException e) {
            return null; // signal fallback
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return out;
    }

    /** Row count for one thread in one table. Metadata only, never content. */
    private int countForUri(Uri table, long threadId) {
        Cursor cursor = null;
        try {
            cursor = resolver.query(table, new String[]{"_id"},
                    "thread_id = ?", new String[]{String.valueOf(threadId)}, null);
            return cursor == null ? -1 : cursor.getCount();
        } catch (SecurityException | SQLiteException e) {
            return -2;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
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
