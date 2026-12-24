// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.transport.sms;

/**
 * Pure-JVM multipart SMS reassembly. Concatenated segments carry a 1-based
 * sequence number and a total count; a batch is complete when every slot is
 * filled. Malformed batches fail closed with IllegalArgumentException.
 */
public final class SmsAssembler {

    public static final class Segment {
        private final int sequence;
        private final int total;
        private final String body;

        public Segment(int sequence, int total, String body) {
            this.sequence = sequence;
            this.total = total;
            this.body = body;
        }

        public int sequence() {
            return sequence;
        }

        public int total() {
            return total;
        }

        public String body() {
            return body;
        }
    }

    private SmsAssembler() {
    }

    public static String assemble(java.util.List<Segment> segments) {
        if (segments == null || segments.isEmpty()) {
            throw new IllegalArgumentException("no segments");
        }
        int total = segments.get(0).total();
        if (total < 1) {
            throw new IllegalArgumentException("bad total: " + total);
        }
        java.util.List<String> slots = new java.util.ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            slots.add(null);
        }
        for (Segment segment : segments) {
            if (segment.total() != total) {
                throw new IllegalArgumentException("mixed totals in one batch");
            }
            if (segment.sequence() < 1 || segment.sequence() > total) {
                throw new IllegalArgumentException("bad sequence: " + segment.sequence());
            }
            if (slots.get(segment.sequence() - 1) != null) {
                throw new IllegalArgumentException("duplicate segment " + segment.sequence());
            }
            if (segment.body() == null) {
                throw new IllegalArgumentException("null segment body");
            }
            slots.set(segment.sequence() - 1, segment.body());
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < total; i++) {
            if (slots.get(i) == null) {
                throw new IllegalArgumentException("missing segment " + (i + 1) + " of " + total);
            }
            out.append(slots.get(i));
        }
        return out.toString();
    }
}
