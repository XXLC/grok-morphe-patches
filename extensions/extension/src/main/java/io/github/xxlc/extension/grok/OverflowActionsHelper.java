package io.github.xxlc.extension.grok;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Transfers enabled Heart (Like/Unlike) and Share actions stripped from the primary
 * Imagine post action pill into the 3-dots overflow sheet without duplicating Grok's
 * visibility/moderation rules or using reflection.
 */
public final class OverflowActionsHelper {
    private static final class Entry {
        final Object postState;
        final List<Object> actions;

        Entry(Object postState, List<Object> actions) {
            this.postState = postState;
            this.actions = actions;
        }
    }

    private static final ThreadLocal<Entry> LAST = new ThreadLocal<>();

    private OverflowActionsHelper() {}

    public static void record(Object postState, Object heartAction, Object shareAction) {
        List<Object> list;
        if (heartAction == null && shareAction == null) {
            list = Collections.emptyList();
        } else {
            list = new ArrayList<>(2);
            if (heartAction != null) {
                list.add(heartAction);
            }
            if (shareAction != null) {
                list.add(shareAction);
            }
        }
        LAST.set(new Entry(postState, list));
    }

    public static boolean hasCached(Object postState) {
        Entry entry = LAST.get();
        return entry != null && entry.postState == postState;
    }

    public static List<Object> getMovedActions(Object postState) {
        Entry entry = LAST.get();
        if (entry == null || entry.postState != postState || entry.actions.isEmpty()) {
            return null;
        }
        return entry.actions;
    }
}
