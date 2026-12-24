// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

/**
 * Attachment reference. contentUri is a String (not android.net.Uri) so this
 * module stays JVM-only; the Android boundary converts it.
 */
public final class Attachment {
    private final String contentUri;
    private final String mimeType;
    private final long sizeBytes;
    private final String name;

    public Attachment(String contentUri, String mimeType, long sizeBytes, String name) {
        if (contentUri == null) {
            throw new IllegalArgumentException("contentUri must not be null");
        }
        if (mimeType == null) {
            throw new IllegalArgumentException("mimeType must not be null");
        }
        this.contentUri = contentUri;
        this.mimeType = mimeType;
        this.sizeBytes = sizeBytes;
        this.name = name;
    }

    public String contentUri() {
        return contentUri;
    }

    public String mimeType() {
        return mimeType;
    }

    public long sizeBytes() {
        return sizeBytes;
    }

    public String name() {
        return name;
    }
}
