// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Minimal conversation handle. History lives in the system telephony DB, not here. */
public final class Conversation {
    private final String id;
    private final List<Participant> participants;
    private final String title;

    public Conversation(String id, List<Participant> participants, String title) {
        if (id == null) {
            throw new IllegalArgumentException("id must not be null");
        }
        if (participants == null) {
            throw new IllegalArgumentException("participants must not be null");
        }
        this.id = id;
        this.participants = Collections.unmodifiableList(new ArrayList<>(participants));
        this.title = title;
    }

    public String id() {
        return id;
    }

    public List<Participant> participants() {
        return participants;
    }

    public String title() {
        return title;
    }
}
