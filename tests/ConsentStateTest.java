package com.alsayed.proxy;

public final class ConsentStateTest {
    public static void main(String[] args) {
        int v = ConsentState.VERSION;
        ConsentState legacy = new ConsentState(1, 100, true, 150);
        assert !legacy.accepted() && !legacy.sharing && legacy.sharingChangedAt == 0;
        assert !legacy.save(true, false, 200).sharing;
        ConsentState fresh = new ConsentState(0, 0, false, 0);
        assert !fresh.accepted() && !fresh.sharing;
        try {
            fresh.save(false, true, 100);
            throw new AssertionError("unchecked terms accepted");
        } catch (IllegalArgumentException expected) {}
        ConsentState terms = fresh.save(true, false, 100);
        assert terms.accepted() && !terms.sharing && terms.sharingChangedAt == 0;
        assert fresh.save(true, true, 100).sharing;
        ConsentState opted = terms.save(true, true, 120);
        assert opted.acceptedAt == 100 && opted.sharing && opted.sharingChangedAt == 120;
        ConsentState reload = new ConsentState(v, opted.acceptedAt, true, opted.sharingChangedAt);
        assert reload.accepted() && reload.sharing;
        assert reload.save(true, true, 130).sharingChangedAt == 120;
        ConsentState revoked = reload.save(true, false, 145);
        assert !revoked.sharing && revoked.sharingChangedAt == 145 && revoked.acceptedAt == 100;
        ConsentState changed = new ConsentState(v-1, 100, true, 120);
        assert !changed.accepted() && !changed.sharing;
        assert !new ConsentState(v, 100, true, 0).sharing;
        System.out.println("PASS: terms acceptance and independent optional sharing, restart, withdrawal, version changes");
    }
}
