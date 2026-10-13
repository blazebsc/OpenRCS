// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

import java.util.List;
import java.util.Objects;

/** Minimal conversation handle. History lives in the system telephony DB, not here. */
public record Conversation(String id, List<Participant> participants, String title) {
    public Conversation {
        Objects.requireNonNull(id, "id");
        participants = List.copyOf(Objects.requireNonNull(participants, "participants"));
    }
}
