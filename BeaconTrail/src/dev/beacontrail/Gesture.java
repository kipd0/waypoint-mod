package dev.beacontrail;

/** Consume the press once. A release after the manager opens never places a mark. */
final class Gesture {
    enum Action { NONE, PLACE, MANAGE }
    private long start;
    private boolean tracking;

    void reset() { tracking = false; }

    Action update(boolean pressed, boolean down, long nanos) {
        if (pressed && !tracking) {
            tracking = true;
            start = nanos;
        }
        if (!tracking) return Action.NONE;
        if (nanos - start >= 350_000_000L) {
            reset();
            return Action.MANAGE;
        }
        if (!down) {
            reset();
            return Action.PLACE;
        }
        return Action.NONE;
    }
}
