package com.kdt;

/** Bounded, thread-safe console-view backlog. Never replaces or truncates the actual log file. */
final class LogUiBuffer {
    private final int limit;
    private final StringBuilder pending = new StringBuilder();
    private boolean scheduled;

    LogUiBuffer(int limit) {
        if (limit <= 0) throw new IllegalArgumentException("Invalid log view backlog size");
        this.limit = limit;
    }

    /** Returns true only for the first chunk, so producers schedule one UI callback per batch. */
    synchronized boolean append(String text) {
        if (text == null) return false;
        int start = Math.max(0, text.length() - (limit - 1));
        pending.append(text, start, text.length()).append('\n');
        if (pending.length() > limit) pending.delete(0, pending.length() - limit);
        if (scheduled) return false;
        scheduled = true;
        return true;
    }

    synchronized String drain() {
        String result = pending.toString();
        pending.setLength(0);
        scheduled = false;
        return result;
    }

    synchronized void clear() {
        pending.setLength(0);
        scheduled = false;
    }

    /** Keep the newest console characters when the rendered text itself exceeds its bound. */
    static String boundedTail(CharSequence old, String batch, int maxLength) {
        if (batch.length() >= maxLength) return batch.substring(batch.length() - maxLength);
        int start = Math.max(0, old.length() - (maxLength - batch.length()));
        return new StringBuilder(maxLength).append(old, start, old.length()).append(batch).toString();
    }
}
