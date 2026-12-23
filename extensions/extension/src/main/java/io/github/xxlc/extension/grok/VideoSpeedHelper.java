package io.github.xxlc.extension.grok;

/**
 * Playback speed cycling and label formatting for the Imagine media viewer speed pill.
 * Order starts at 1x so common faster speeds (1.25x, 1.5x, 2x) are 1-3 taps away,
 * followed by slow-motion speeds (0.5x, 0.75x) and back to 1x.
 */
public final class VideoSpeedHelper {
    private static final float[] SPEEDS = {1.0f, 1.25f, 1.5f, 2.0f, 0.5f, 0.75f};
    private static final String[] LABELS = {"1x", "1.25x", "1.5x", "2x", "0.5x", "0.75x"};

    private VideoSpeedHelper() {}

    public static String initialLabel() {
        return "1x";
    }

    public static float nextSpeed(String currentLabel) {
        int idx = indexOfLabel(currentLabel);
        int next = (idx + 1) % SPEEDS.length;
        return SPEEDS[next];
    }

    public static float parseSpeed(String label) {
        int idx = indexOfLabel(label);
        return idx >= 0 ? SPEEDS[idx] : 1.0f;
    }

    public static String formatSpeed(float speed) {
        for (int i = 0; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - speed) < 0.01f) {
                return LABELS[i];
            }
        }
        return "1x";
    }

    private static int indexOfLabel(String label) {
        if (label != null) {
            for (int i = 0; i < LABELS.length; i++) {
                if (LABELS[i].equals(label)) {
                    return i;
                }
            }
        }
        return 0;
    }
}
