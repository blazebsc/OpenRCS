/* SPDX-License-Identifier: GPL-3.0-only */
/*
 * Tiny raw mount(2)/umount2(2) helper for the RCS root lab.
 * Toybox `mount` cannot change propagation on this device; the lab
 * needs MS_REC|MS_PRIVATE on bind mounts so overmounting /system/priv-app
 * does not propagate into the bind source (see docs/research/rcs-root-lab.md).
 *
 * Build (NDK):
 *   $NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang \
 *       -O2 -static labmount.c -o labmount
 *
 * Usage: labmount private <path> | bind <src> <dst> | tmpfs <path> <opts> | umount <path>
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <errno.h>
#include <sys/mount.h>

int main(int argc, char **argv) {
    if (argc < 3) {
        fprintf(stderr, "usage: private <path> | bind <src> <dst> | tmpfs <path> <opts> | umount <path>\n");
        return 2;
    }
    int rc = -1;
    if (strcmp(argv[1], "private") == 0) {
        rc = mount(NULL, argv[2], NULL, MS_REC | MS_PRIVATE, NULL);
    } else if (strcmp(argv[1], "bind") == 0 && argc >= 4) {
        rc = mount(argv[2], argv[3], NULL, MS_BIND | MS_REC, NULL);
    } else if (strcmp(argv[1], "tmpfs") == 0 && argc >= 4) {
        rc = mount("tmpfs", argv[2], "tmpfs", 0, argv[3]);
    } else if (strcmp(argv[1], "umount") == 0) {
        rc = umount2(argv[2], 0);
        if (rc != 0) {
            rc = umount2(argv[2], MNT_DETACH);
        }
    } else {
        return 2;
    }
    if (rc != 0) {
        fprintf(stderr, "labmount %s failed: errno=%d (%s)\n", argv[1], errno, strerror(errno));
        return 1;
    }
    return 0;
}
