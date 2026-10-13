// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

import java.util.Objects;

/**
 * Attachment reference. contentUri is a String (not android.net.Uri) so this
 * module stays JVM-only; the Android boundary converts it.
 */
public record Attachment(String contentUri, String mimeType, long sizeBytes, String name) {
    public Attachment {
        Objects.requireNonNull(contentUri, "contentUri");
        Objects.requireNonNull(mimeType, "mimeType");
    }
}
