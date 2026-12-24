// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

/** A participant in a conversation. Numbers are E.164-ish strings; never parsed here. */
public final class Participant {
    private final String address;
    private final String displayName;

    public Participant(String address, String displayName) {
        if (address == null) {
            throw new IllegalArgumentException("address must not be null");
        }
        this.address = address;
        this.displayName = displayName;
    }

    public String address() {
        return address;
    }

    public String displayName() {
        return displayName;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Participant)) {
            return false;
        }
        Participant other = (Participant) o;
        return address.equals(other.address)
                && (displayName == null ? other.displayName == null
                        : displayName.equals(other.displayName));
    }

    @Override
    public int hashCode() {
        return 31 * address.hashCode() + (displayName == null ? 0 : displayName.hashCode());
    }

    @Override
    public String toString() {
        return "Participant(" + address + ")";
    }
}
