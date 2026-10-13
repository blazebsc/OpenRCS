// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

import java.util.Objects;

/** A participant in a conversation. Numbers are E.164-ish strings; never parsed here. */
public record Participant(String address, String displayName) {
    public Participant {
        Objects.requireNonNull(address, "address");
    }
}
