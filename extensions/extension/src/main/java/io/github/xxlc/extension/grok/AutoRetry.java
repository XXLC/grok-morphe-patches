package io.github.xxlc.extension.grok;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Queues Imagine generations that failed with Grok's "too many media generations in progress"
 * error and retries them one at a time through the app's own Retry action, with growing delays.
 */
public final class AutoRetry {
    private static final String TAG = "GrokAutoRetry";
    private static final String BUSY_ERROR = ".ConcurrencyLimitException";
    private static final int MAX_ATTEMPTS = 6;
    private static final long BASE_DELAY_MS = 5_000;
    private static final long MAX_DELAY_MS = 60_000;
    private static final long GAP_MS = 3_000;
    private static final long FORGET_MS = 10 * 60_000;

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    /** Post id to the time (elapsedRealtime) it becomes due, in the order the failures arrived. */
    private static final LinkedHashMap<Object, Long> QUEUE = new LinkedHashMap<>();
    /** Post id to {attempts used, last failure time}; reset after FORGET_MS without a failure. */
    private static final Map<Object, long[]> ATTEMPTS = new HashMap<>();
    private static final Runnable TICK = AutoRetry::tick;

    private static WeakReference<Object> viewModel = new WeakReference<>(null);
    private static String retryMethodName;
    private static boolean tickScheduled;

    private AutoRetry() {
    }

    /** Remembers the post view model whose retry method re-sends a held failed placeholder. */
    public static void attach(Object model, String methodName) {
        synchronized (AutoRetry.class) {
            viewModel = new WeakReference<>(model);
            retryMethodName = methodName;
        }
    }

    /** Called after Grok holds a failed placeholder. Queues it when the error is the busy error. */
    public static void onHeld(Object postId, Object error) {
        try {
            if (postId == null || error == null || !error.getClass().getName().endsWith(BUSY_ERROR)) {
                return;
            }
            int attempt;
            long delay;
            synchronized (AutoRetry.class) {
                long now = SystemClock.elapsedRealtime();
                long[] state = ATTEMPTS.get(postId);
                if (state == null || now - state[1] > FORGET_MS) {
                    state = new long[] {0, now};
                    ATTEMPTS.put(postId, state);
                }
                if (state[0] >= MAX_ATTEMPTS) {
                    return; // Give up; the manual Retry button stays on the error screen.
                }
                state[0]++;
                state[1] = now;
                attempt = (int) state[0];
                delay = Math.min(BASE_DELAY_MS << (attempt - 1), MAX_DELAY_MS);
                QUEUE.put(postId, now + delay);
                scheduleTick(delay);
            }
            Notify.autoRetry(attempt, MAX_ATTEMPTS, delay / 1000);
        } catch (Throwable t) {
            Log.w(TAG, "Could not queue retry", t);
        }
    }

    // Caller holds the class lock.
    private static void scheduleTick(long delayMs) {
        if (!tickScheduled) {
            tickScheduled = true;
            HANDLER.postDelayed(TICK, delayMs);
        }
    }

    private static void tick() {
        Object postId = null;
        Object model;
        String methodName;
        synchronized (AutoRetry.class) {
            tickScheduled = false;
            long now = SystemClock.elapsedRealtime();
            long earliest = Long.MAX_VALUE;
            Iterator<Map.Entry<Object, Long>> it = QUEUE.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Object, Long> entry = it.next();
                if (entry.getValue() <= now) {
                    postId = entry.getKey();
                    it.remove();
                    break;
                }
                earliest = Math.min(earliest, entry.getValue());
            }
            if (postId == null) {
                if (earliest != Long.MAX_VALUE) {
                    scheduleTick(earliest - now);
                }
                return;
            }
            model = viewModel.get();
            methodName = retryMethodName;
            if (!QUEUE.isEmpty()) {
                scheduleTick(GAP_MS);
            }
        }
        retry(model, methodName, postId);
    }

    private static void retry(Object model, String methodName, Object postId) {
        if (model == null || methodName == null) {
            return;
        }
        try {
            for (Method method : model.getClass().getDeclaredMethods()) {
                Class<?>[] types = method.getParameterTypes();
                if (method.getName().equals(methodName) && types.length == 1
                        && types[0].isInstance(postId)) {
                    method.setAccessible(true);
                    method.invoke(model, postId);
                    return;
                }
            }
            Log.w(TAG, "Retry method not found: " + methodName);
        } catch (Throwable t) {
            Log.w(TAG, "Retry failed", t);
        }
    }
}
