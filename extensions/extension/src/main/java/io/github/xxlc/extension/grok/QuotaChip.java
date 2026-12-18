package io.github.xxlc.extension.grok;

/**
 * Holds the latest Imagine usage state and its event callback, captured where Grok draws its usage
 * chip, so the library header can draw the same chip without owning that state.
 */
public final class QuotaChip {
    private static volatile Object state;
    private static volatile Object events;

    private QuotaChip() {
    }

    public static void capture(Object usageState, Object eventCallback) {
        if (usageState != null && eventCallback != null) {
            state = usageState;
            events = eventCallback;
        }
    }

    /** Usage state, or null before any screen with the chip was composed. */
    public static Object state() {
        return events == null ? null : state;
    }

    public static Object events() {
        return events;
    }
}
