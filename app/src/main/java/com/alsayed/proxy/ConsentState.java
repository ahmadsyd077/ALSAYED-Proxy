package com.alsayed.proxy;

/** Local preference for a generated record ID and creation time only. Never authorizes access to a proxy or its credentials. */
final class ConsentState {
    static final int VERSION = 2;
    final long acceptedAt;
    final boolean sharing;
    final long sharingChangedAt;

    ConsentState(int version, long acceptedAt, boolean sharing, long changedAt) {
        this.acceptedAt = version == VERSION && acceptedAt > 0 ? acceptedAt : 0;
        this.sharingChangedAt = accepted() && changedAt > 0 ? changedAt : 0;
        this.sharing = this.sharingChangedAt > 0 && sharing;
    }

    boolean accepted() { return acceptedAt > 0; }

    ConsentState save(boolean termsChecked, boolean sharingChecked, long now) {
        if (!termsChecked || now <= 0) throw new IllegalArgumentException();
        return new ConsentState(VERSION, accepted() ? acceptedAt : now, sharingChecked,
                sharingChecked == sharing ? sharingChangedAt : now);
    }
}
