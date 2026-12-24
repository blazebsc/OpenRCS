// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.sms;

import org.openrcs.model.Attachment;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-JVM MMS composition: turns (text, optional single attachment)
 * into the provider part list + SMIL body that AndroidMmsSender
 * writes to the Telephony.Mms provider. No Android types here so the
 * composition rules are unit-testable without a device.
 *
 * v1 limits (honest): one attachment, no subject (the Message model
 * has no subject field), size cap supplied by the caller.
 */
public final class MmsComposer {

    public static final int CHARSET_UTF8 = 106;
    public static final long DEFAULT_MAX_BYTES = 300_000L;
    private static final long OVERHEAD_BYTES = 4096L;

    /** One provider part row to write. Exactly one of text/attachment is set. */
    public static final class Part {
        private final int seq;
        private final String contentType;
        private final String name;
        private final int charset;
        private final String text;
        private final Attachment attachment;

        Part(int seq, String contentType, String name, int charset,
                String text, Attachment attachment) {
            this.seq = seq;
            this.contentType = contentType;
            this.name = name;
            this.charset = charset;
            this.text = text;
            this.attachment = attachment;
        }

        public int seq() { return seq; }
        public String contentType() { return contentType; }
        public String name() { return name; }
        public int charset() { return charset; }
        public String text() { return text; }
        public Attachment attachment() { return attachment; }
    }

    public static final class Composition {
        private final List<Part> parts;
        private final long totalBytes;

        Composition(List<Part> parts, long totalBytes) {
            this.parts = Collections.unmodifiableList(new ArrayList<>(parts));
            this.totalBytes = totalBytes;
        }

        /** SMIL part first (seq 0), then media parts in display order. */
        public List<Part> parts() { return parts; }
        public long totalBytes() { return totalBytes; }
    }

    private MmsComposer() { }

    public static Composition compose(String text, Attachment attachment, long maxBytes) {
        String body = text == null ? "" : text;
        if (body.isEmpty() && attachment == null) {
            throw new IllegalArgumentException("empty MMS: no text and no attachment");
        }
        long total = OVERHEAD_BYTES
                + (body.isEmpty() ? 0 : body.getBytes(StandardCharsets.UTF_8).length)
                + (attachment == null ? 0 : Math.max(0L, attachment.sizeBytes()));
        if (maxBytes > 0 && total > maxBytes) {
            throw new IllegalArgumentException(
                    "MMS too large: " + total + " bytes > carrier max " + maxBytes);
        }

        List<Part> media = new ArrayList<>();
        if (!body.isEmpty()) {
            media.add(new Part(1, "text/plain", "text", CHARSET_UTF8, body, null));
        }
        if (attachment != null) {
            String name = sanitizeName(attachment.name(), attachment.contentUri(),
                    "attachment" + (media.size() + 1));
            media.add(new Part(media.size() + 1, attachment.mimeType(), name, 0,
                    null, attachment));
        }

        List<Part> parts = new ArrayList<>();
        // Name is mandatory: the platform PduComposer rejects any part
        // whose name/filename/content-location/content-ID are all null,
        // and SMIL is the first part it encodes (verified in Samsung's
        // framework PduComposer, on-device failures 2026-12-24).
        // Seq -1 for SMIL, matching AOSP PduPersister.persistPart.
        parts.add(new Part(-1, "application/smil", "smil", CHARSET_UTF8,
                buildSmil(media), null));
        parts.addAll(media);
        return new Composition(parts, total);
    }

    private static String buildSmil(List<Part> media) {
        StringBuilder smil = new StringBuilder(256);
        smil.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>");
        smil.append("<smil><head><layout>");
        smil.append("<root-layout width=\"320px\" height=\"480px\"/>");
        smil.append("<region id=\"Text\" left=\"0\" top=\"0\" width=\"320px\" height=\"480px\"/>");
        smil.append("</layout></head><body>");
        for (Part part : media) {
            smil.append("<par dur=\"8000ms\"><media src=\"")
                    .append(escapeXml(part.name()))
                    .append("\"/></par>");
        }
        smil.append("</body></smil>");
        return smil.toString();
    }

    /** Basename only, [A-Za-z0-9._-] kept, everything else becomes '_'. */
    static String sanitizeName(String name, String fallbackUri, String fallback) {
        String candidate = name;
        if (candidate == null || candidate.trim().isEmpty()) {
            candidate = fallbackUri;
        }
        if (candidate != null) {
            int slash = Math.max(candidate.lastIndexOf('/'), candidate.lastIndexOf('\\'));
            if (slash >= 0) {
                candidate = candidate.substring(slash + 1);
            }
        }
        if (candidate != null) {
            StringBuilder clean = new StringBuilder(candidate.length());
            for (int i = 0; i < candidate.length(); i++) {
                char c = candidate.charAt(i);
                boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                        || (c >= '0' && c <= '9') || c == '.' || c == '_' || c == '-';
                clean.append(ok ? c : '_');
            }
            candidate = clean.toString();
            while (candidate.startsWith(".")) {
                candidate = candidate.substring(1);
            }
            if (!candidate.isEmpty()) {
                return candidate;
            }
        }
        return fallback;
    }

    private static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }
}
