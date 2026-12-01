package ru.stepanyaa.redstoneDetector.core;

import java.util.Collection;

public final class ClaimProtection {
    private ClaimProtection() { }

    public static boolean skipForeignOnly(boolean enabled, Collection<String> claimOwners,
                                          Collection<String> ownOwners) {
        if (!enabled) return false;
        if (claimOwners == null || claimOwners.isEmpty()
                || ownOwners == null || ownOwners.isEmpty()) return true;
        for (String owner : claimOwners) {
            if (owner == null) continue;
            for (String trusted : ownOwners) {
                if (trusted != null && owner.equalsIgnoreCase(trusted)) return true;
            }
        }
        return false;
    }
}
