// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import java.util.Objects;

/** Inbound SMS as parsed at the Android boundary. Transport-agnostic from here on. */
public final class ReceivedText {
    private final int subscriptionId;
    private final String sender;
    private final String body;
    private final long timestampMillis;

    public ReceivedText(int subscriptionId, String sender, String body, long timestampMillis) {
        Objects.requireNonNull(sender, "sender");
        Objects.requireNonNull(body, "body");
        this.subscriptionId = subscriptionId;
        this.sender = sender;
        this.body = body;
        this.timestampMillis = timestampMillis;
    }

    public int subscriptionId() {
        return subscriptionId;
    }

    public String sender() {
        return sender;
    }

    public String body() {
        return body;
    }

    public long timestampMillis() {
        return timestampMillis;
    }
}
