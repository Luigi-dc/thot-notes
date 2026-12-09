package app.thot.ui;

import app.thot.ui.nav.FrameBudget;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The blur's cost, measured: a median over the last pictures, so one slow frame decides nothing. */
class FrameBudgetTest {

    private static final long MS = 1_000_000;

    @Test
    void quietUnderBudget() {
        FrameBudget budget = new FrameBudget(30, 4 * MS);
        for (int i = 0; i < 30; i++) assertFalse(budget.record(2 * MS));
        assertFalse(budget.exceeded());
    }

    @Test
    void tripsOnceOverBudget() {
        FrameBudget budget = new FrameBudget(30, 4 * MS);
        for (int i = 0; i < 29; i++) assertFalse(budget.record(6 * MS), "not before the window is full");
        assertTrue(budget.record(6 * MS));
        assertTrue(budget.exceeded());
        assertFalse(budget.record(6 * MS), "only once");
        assertTrue(budget.exceeded());
    }

    @Test
    void medianIgnoresSpikes() {
        FrameBudget budget = new FrameBudget(30, 4 * MS);
        for (int i = 0; i < 28; i++) budget.record(2 * MS);
        assertFalse(budget.record(50 * MS));
        assertFalse(budget.record(50 * MS));
        assertFalse(budget.exceeded());
        assertEquals(2 * MS, budget.medianNanos());
    }

    @Test
    void resetForgetsTheVerdictAndTheSamples() {
        FrameBudget budget = new FrameBudget(30, 4 * MS);
        for (int i = 0; i < 30; i++) budget.record(6 * MS);
        assertTrue(budget.exceeded());
        budget.reset();
        assertFalse(budget.exceeded());
        assertEquals(0, budget.medianNanos());
        for (int i = 0; i < 29; i++) assertFalse(budget.record(6 * MS), "a full new window is needed");
        assertTrue(budget.record(6 * MS));
    }
}
