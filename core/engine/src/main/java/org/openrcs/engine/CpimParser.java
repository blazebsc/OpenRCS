// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal strict CPIM parser (RFC 3862) for the direct-carrier path:
 * headers, one blank line, then the MIME body. Anything else fails
 * closed with IllegalArgumentException so malformed traffic can never
 * be mistaken for content.
 */
public final class CpimParser {

    public static final class CpimMessage {
        private final Map<String, String> headers;
        private final String body;

        CpimMessage(Map<String, String> headers, String body) {
            this.headers = headers;
            this.body = body;
        }

        public Map<String, String> headers() {
            return headers;
        }

        public String body() {
            return body;
        }
    }

    private CpimParser() {
    }

    public static CpimMessage parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalArgumentException("empty CPIM message");
        }
        String normalized = raw.replace("\r\n", "\n");
        int split = normalized.indexOf("\n\n");
        if (split < 0) {
            throw new IllegalArgumentException("CPIM message has no header/body separator");
        }
        Map<String, String> headers = new LinkedHashMap<>();
        for (String line : normalized.substring(0, split).split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw new IllegalArgumentException("malformed CPIM header line: '" + line + "'");
            }
            String name = line.substring(0, colon).trim();
            String value = line.substring(colon + 1).trim();
            if (name.isEmpty() || value.isEmpty()) {
                throw new IllegalArgumentException("malformed CPIM header line: '" + line + "'");
            }
            headers.put(name, value);
        }
        if (headers.isEmpty()) {
            throw new IllegalArgumentException("CPIM message has no headers");
        }
        return new CpimMessage(
                Collections.unmodifiableMap(new LinkedHashMap<>(headers)),
                normalized.substring(split + 2));
    }
}
