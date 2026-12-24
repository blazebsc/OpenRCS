// SPDX-License-Identifier: GPL-3.0-only
package org.openrcs.model;

/** Transport that actually carried a message. Never guessed: UNKNOWN means unproven. */
public enum Transport {
    SMS,
    MMS,
    RCS,
    UNKNOWN
}
