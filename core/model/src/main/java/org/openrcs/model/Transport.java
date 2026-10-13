// SPDX-License-Identifier: Apache-2.0
package org.openrcs.model;

/** Transport that actually carried a message. Never guessed: UNKNOWN means unproven. */
public enum Transport {
    SMS,
    MMS,
    RCS,
    UNKNOWN
}
