// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.sdk;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * What the probe found on this device. {@code rcsDetail} is a human-readable
 * reason (e.g. "no RCS backend; system privilege required") — UI-safe,
 * never a stack trace.
 */
public final class BackendReport {

    public enum Backend {
        SMS,
        RCS_DIRECT
    }

    private final Set<Backend> available;
    private final String rcsDetail;

    public BackendReport(Set<Backend> available, String rcsDetail) {
        if (available == null) {
            throw new IllegalArgumentException("available must not be null");
        }
        if (rcsDetail == null) {
            throw new IllegalArgumentException("rcsDetail must not be null");
        }
        this.available = Collections.unmodifiableSet(new HashSet<>(available));
        this.rcsDetail = rcsDetail;
    }

    public Set<Backend> available() {
        return available;
    }

    public String rcsDetail() {
        return rcsDetail;
    }

    public boolean hasRcs() {
        return available.contains(Backend.RCS_DIRECT);
    }
}
