// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.messenger;

import android.content.ContentResolver;
import android.database.Cursor;
import android.database.sqlite.SQLiteException;
import android.net.Uri;
import android.provider.ContactsContract;

import java.util.HashMap;
import java.util.Map;

/**
 * E.164 → display-name lookup with a small in-memory cache. Returns the raw
 * address when there is no match or no permission — never null, never a crash.
 */
public final class ContactNames {

    private static final int MAX_CACHED = 200;
    private final Map<String, String> cache = new HashMap<>();

    public String displayName(ContentResolver resolver, String address) {
        if (address == null) {
            return null;
        }
        synchronized (cache) {
            String hit = cache.get(address);
            if (hit != null) {
                return hit;
            }
        }
        String name = lookup(resolver, address);
        String shown = name == null ? address : name;
        synchronized (cache) {
            if (cache.size() >= MAX_CACHED) {
                cache.clear();
            }
            cache.put(address, shown);
        }
        return shown;
    }

    private static String lookup(ContentResolver resolver, String address) {
        Cursor cursor = null;
        try {
            Uri uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address));
            cursor = resolver.query(uri,
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(0);
            }
        } catch (SecurityException | SQLiteException | IllegalArgumentException ignored) {
            // No permission or vendor quirk: caller falls back to the address.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }
}
