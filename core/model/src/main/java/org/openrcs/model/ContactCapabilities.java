// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Per-recipient RCS capability. {@link #unknown} never claims availability:
 * absence of evidence is reported as absence, so the UI cannot show RCS
 * features a backend did not confirm.
 */
public final class ContactCapabilities {

    public enum Capability {
        CHAT_1TO1,
        GROUP_CHAT,
        FILE_TRANSFER,
        READ_RECEIPT,
        TYPING_INDICATOR,
        REACTION
    }

    private final String address;
    private final boolean rcsAvailable;
    private final Set<Capability> features;

    public ContactCapabilities(String address, boolean rcsAvailable, Set<Capability> features) {
        if (address == null) {
            throw new IllegalArgumentException("address must not be null");
        }
        if (features == null) {
            throw new IllegalArgumentException("features must not be null");
        }
        if (!rcsAvailable && !features.isEmpty()) {
            throw new IllegalArgumentException("unavailable contact must not list features");
        }
        this.address = address;
        this.rcsAvailable = rcsAvailable;
        this.features = Collections.unmodifiableSet(new HashSet<>(features));
    }

    public String address() {
        return address;
    }

    public boolean rcsAvailable() {
        return rcsAvailable;
    }

    public Set<Capability> features() {
        return features;
    }

    public static ContactCapabilities unknown(String address) {
        return new ContactCapabilities(address, false, Collections.<Capability>emptySet());
    }
}
