package app.thot.ui.screens;

import app.thot.ui.theme.Palette;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

import java.util.List;

/**
 * Pixel charts drawn on a JavaFX {@link Canvas} (no java.awt, no chart library).
 * Modes: daily expense bars, horizontal category blocks and monthly income/expense
 * grouped bars. Colours come from Palette, so the charts read on both themes; categories
 * are also named in the accompanying lists.
 */
public final class FinanceChart extends Region {

    /** As many colours as the -fx-cat-N tokens in thot-style.css; they live in {@link Palette}. */
    public static final int CATEGORY_COLORS = Palette.COUNT;

    private final Canvas canvas = new Canvas(0, 0);
    private List<List<FinanceSlices.Slice>> stacks = List.of();
    private int todayIndex = -1;
    private List<FinanceSlices.Slice> blocks = List.of();
    /** The category slices are drawn as a ring instead of a strip. */
    private boolean ring;
    private List<Long> monthlyIncome = List.of();
    private List<Long> monthlyExpense = List.of();

    public FinanceChart() {
        getStyleClass().add("finance-chart");
        setMinHeight(120);
        setPrefHeight(140);
        getChildren().add(canvas);
        widthProperty().addListener((o, a, b) -> redraw());
        heightProperty().addListener((o, a, b) -> redraw());
        sceneProperty().addListener((o, a, b) -> redraw());
    }

    /** One stack of category slices per day; {@code todayIndex} is the day to outline, or -1. */
    public void setDailyStacks(List<List<FinanceSlices.Slice>> days, int todayIndex) {
        this.stacks = days == null ? List.of() : days;
        this.todayIndex = todayIndex;
        this.blocks = List.of();
        this.monthlyIncome = List.of();
        this.monthlyExpense = List.of();
        redraw();
    }

    /** The slices are drawn as a strip of rounded segments, in the order given (largest first). */
    public void setCategoryBlocks(List<FinanceSlices.Slice> slices) {
        this.ring = false;
        this.blocks = slices == null ? List.of() : slices;
        this.stacks = List.of();
        this.todayIndex = -1;
        this.monthlyIncome = List.of();
        this.monthlyExpense = List.of();
        redraw();
    }

    /** The slices as a ring, clockwise from the top in the order given (largest first): the phone's chart. */
    public void setCategoryRing(List<FinanceSlices.Slice> slices) {
        setCategoryBlocks(slices);
        this.ring = true;
        redraw();
    }

    /** Grouped income (green) / expense (red) bars, one pair per month. */
    public void setMonthlyBars(List<Long> income, List<Long> expense) {
        this.monthlyIncome = income == null ? List.of() : income;
        this.monthlyExpense = expense == null ? List.of() : expense;
        this.stacks = List.of();
        this.blocks = List.of();
        redraw();
    }

    private void redraw() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) {
            canvas.setWidth(1);
            canvas.setHeight(1);
            return;
        }
        canvas.setWidth(w);
        canvas.setHeight(h);
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);

        if (!stacks.isEmpty()) drawDailyBars(g, w, h);
        else if (!blocks.isEmpty() && ring) drawCategoryRing(g, w, h);
        else if (!blocks.isEmpty()) drawCategoryBlocks(g, w, h);
        else if (!monthlyIncome.isEmpty()) drawMonthlyBars(g, w, h);
    }

    private boolean light() {
        return getScene() != null && getScene().getRoot() != null
                && getScene().getRoot().getStyleClass().contains("theme-light");
    }

    private Color category(int index) {
        return Palette.category(index, light());
    }

    private static long total(List<FinanceSlices.Slice> day) {
        long sum = 0;
        for (FinanceSlices.Slice slice : day) sum += slice.cents();
        return sum;
    }

    /**
     * One bar per day, stacked by category with a 1px gap between segments; the top segment has
     * rounded corners. A day without expense is a faint mark on the base line, and today is
     * outlined (1px, secondary text colour) without any extra colour.
     */
    private void drawDailyBars(GraphicsContext g, double w, double h) {
        long max = 1;
        for (List<FinanceSlices.Slice> day : stacks) max = Math.max(max, total(day));
        double slot = w / stacks.size();
        double barWidth = Math.max(2, slot * 0.72);
        Color none = Palette.elevated(light());
        double gap = 1;
        for (int i = 0; i < stacks.size(); i++) {
            double x = i * slot + (slot - barWidth) / 2;
            List<FinanceSlices.Slice> day = stacks.get(i);
            long sum = total(day);
            double top = h - 4;
            if (sum <= 0) {
                g.setFill(none);
                g.fillRect(x, h - 4, barWidth, 4);
            } else {
                double barHeight = Math.max(4, (double) sum / max * (h - 6));
                top = h - barHeight;
                double radius = Math.min(barWidth, 6);
                double y = h;
                int n = day.size();
                for (int k = 0; k < n; k++) {
                    FinanceSlices.Slice slice = day.get(k);
                    double segment = k == n - 1 ? y - top : (double) slice.cents() / sum * barHeight - gap;
                    segment = Math.max(1, segment);
                    g.setFill(category(slice.colorIndex()));
                    if (k == n - 1) {
                        g.fillRoundRect(x, y - segment, barWidth, segment, radius, radius);
                        g.fillRect(x, y - Math.min(segment, radius), barWidth, Math.min(segment, radius));
                    } else {
                        g.fillRect(x, y - segment, barWidth, segment);
                    }
                    y -= segment + gap;
                }
            }
            if (i == todayIndex) {
                g.setStroke(Palette.muted(light()));
                g.setLineWidth(1);
                g.strokeRect(x - 1.5, Math.max(0.5, top - 1.5), barWidth + 3, h - Math.max(0.5, top - 1.5) - 0.5);
            }
        }
    }

    /** A strip 10px high, its segments set 3px apart; the ends are rounded. */
    private void drawCategoryBlocks(GraphicsContext g, double w, double h) {
        long total = 0;
        for (FinanceSlices.Slice slice : blocks) total += slice.cents();
        if (total <= 0) return;
        double stripHeight = Math.min(10, h);
        double y = (h - stripHeight) / 2;
        double gap = 3;
        int n = blocks.size();
        double usable = w - gap * (n - 1);
        double x = 0;
        double radius = stripHeight / 2;
        for (int i = 0; i < n; i++) {
            double segWidth = Math.max(1, (double) blocks.get(i).cents() / total * usable);
            g.setFill(category(blocks.get(i).colorIndex()));
            double arc = Math.min(radius * 2, segWidth);
            g.fillRoundRect(x, y, segWidth, stripHeight, arc, arc);
            x += segWidth + gap;
        }
    }

    /** A ring 14px thick, its segments 2 degrees apart when there is more than one. */
    private void drawCategoryRing(GraphicsContext g, double w, double h) {
        long total = 0;
        for (FinanceSlices.Slice slice : blocks) total += slice.cents();
        if (total <= 0) return;
        double thick = 14;
        double size = Math.min(w, h) - thick;
        double x = (w - size) / 2;
        double y = (h - size) / 2;
        int n = blocks.size();
        double gap = n > 1 ? 2 : 0;
        double start = 90;
        g.setLineWidth(thick);
        g.setLineCap(javafx.scene.shape.StrokeLineCap.BUTT);
        for (FinanceSlices.Slice slice : blocks) {
            double sweep = (double) slice.cents() / total * 360;
            g.setStroke(category(slice.colorIndex()));
            g.strokeArc(x, y, size, size, start - gap / 2, -Math.max(0.5, sweep - gap), javafx.scene.shape.ArcType.OPEN);
            start -= sweep;
        }
    }

    private void drawMonthlyBars(GraphicsContext g, double w, double h) {
        long max = 1;
        for (long v : monthlyIncome) max = Math.max(max, v);
        for (long v : monthlyExpense) max = Math.max(max, v);
        int n = monthlyIncome.size();
        if (n == 0) return;
        double slot = w / n;
        double barWidth = Math.max(2, slot * 0.32);
        for (int i = 0; i < n; i++) {
            double ih = (double) monthlyIncome.get(i) / max * (h - 6);
            double eh = (double) monthlyExpense.get(i) / max * (h - 6);
            double x = i * slot + (slot - barWidth * 2 - 2) / 2;
            g.setFill(category(4));
            g.fillRect(x, h - ih - 2, barWidth, Math.max(1, ih));
            g.setFill(category(1));
            g.fillRect(x + barWidth + 2, h - eh - 2, barWidth, Math.max(1, eh));
        }
    }
}
