package app.thot.ui.nav;

import java.util.Arrays;

/**
 * What the glass costs on this phone: the median time of the last pictures against a budget.
 * A median, so that one slow frame (a garbage collection, a busy moment) decides nothing.
 */
public final class FrameBudget {

    private final long[] samples;
    private final long budgetNanos;
    private int count;
    private int next;
    private boolean exceeded;

    public FrameBudget(int window, long budgetNanos) {
        this.samples = new long[window];
        this.budgetNanos = budgetNanos;
    }

    /** Records one picture's time; true only the first time the window is full and its median is over budget. */
    public boolean record(long nanos) {
        samples[next] = nanos;
        next = (next + 1) % samples.length;
        if (count < samples.length) count++;
        if (exceeded || count < samples.length || medianNanos() <= budgetNanos) return false;
        exceeded = true;
        return true;
    }

    /** Forgets every sample and the verdict: the phone gets a fresh window. */
    public void reset() {
        count = 0;
        next = 0;
        exceeded = false;
    }

    public boolean exceeded() {
        return exceeded;
    }

    /** The median of the pictures recorded so far, at most a window of them; 0 before the first. */
    public long medianNanos() {
        if (count == 0) return 0;
        long[] sorted = Arrays.copyOf(samples, count);
        Arrays.sort(sorted);
        return sorted[count / 2];
    }
}
