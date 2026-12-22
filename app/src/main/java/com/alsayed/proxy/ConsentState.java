package com.alsayed.proxy;

/** Local choices for this document version. No network or account access. */
final class ConsentState {
    static final int VERSION = 1;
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
