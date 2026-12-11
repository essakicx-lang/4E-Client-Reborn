package dev.xenon.reborn.setting;

public class NumberSetting extends Setting<Double> {
    private final double min, max, step;

    public NumberSetting(String name, double value, double min, double max, double step) {
        super(name, value); this.min = min; this.max = max; this.step = step;
    }

    public double getMin() { return min; }
    public double getMax() { return max; }

    @Override
    public void set(Double v) {
        if (v == null || Double.isNaN(v) || Double.isInfinite(v)) return;
        double r = Math.round(v / step) * step;
        value = Math.max(min, Math.min(max, r));
    }

    public String display() {
        if (step >= 1) return String.valueOf((int) Math.round(value));
        return String.format(java.util.Locale.ROOT, step < 0.1 ? "%.2f" : "%.1f", value);
    }
}
