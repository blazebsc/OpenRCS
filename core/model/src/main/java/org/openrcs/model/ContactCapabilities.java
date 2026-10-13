// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Per-recipient RCS capability. {@link #unknown} never claims availability:
 * absence of evidence is reported as absence, so the UI cannot show RCS
 * features a backend did not confirm.
 */
public record ContactCapabilities(String address, boolean rcsAvailable, Set<Capability> features) {

    public enum Capability {
        CHAT_1TO1,
        GROUP_CHAT,
        FILE_TRANSFER,
        READ_RECEIPT,
        TYPING_INDICATOR,
        REACTION
    }

    public ContactCapabilities {
        Objects.requireNonNull(address, "address");
        features = Set.copyOf(Objects.requireNonNull(features, "features"));
        if (!rcsAvailable && !features.isEmpty()) {
            throw new IllegalArgumentException("unavailable contact must not list features");
        }
    }

    public static ContactCapabilities unknown(String address) {
        return new ContactCapabilities(address, false, EnumSet.noneOf(Capability.class));
    }
}
