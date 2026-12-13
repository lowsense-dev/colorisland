package io.github.colorisland;

final class Policy {
    static boolean allows(boolean enabled, boolean selected, int mode,
            boolean ongoing, boolean progress, boolean summary) {
        if (!enabled || !selected || summary) return false;
        return switch (mode) {
            case 0 -> progress;
            case 1 -> ongoing || progress;
            case 2 -> true;
            default -> false;
        };
    }

    static int progress(int current, int max) {
        return Math.max(0, Math.min(current, max));
    }
}
