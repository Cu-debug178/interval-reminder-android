package com.example.reviewreminder;

/**
 * Pure-Java ink derivation for arbitrary card surface colours (solid or two-colour gradient).
 *
 * Free card colours can land anywhere on the luminance axis, and around mid-grey neither the dark
 * nor the light design ink reaches WCAG AA on its own. So the body ink is the first candidate that
 * clears 4.5:1 at both gradient ends, preferring the design ink; pure black/white are the fallback
 * because for any single surface one of them always clears 4.5:1 (worst case ≈4.58 at L≈0.18).
 * Secondary and muted inks are then softened toward the surface only as far as their targets allow,
 * and the accent is pulled toward the body ink only as far as it takes to clear the same floor.
 */
public final class CardInk {
    /** Design inks used on curated light and dark paper. */
    public static final int INK_DARK = 0xFF1B2220;
    public static final int INK_LIGHT = 0xFFF6F5F1;
    /** Design accents used on curated light and dark card surfaces. */
    public static final int ACCENT_ON_LIGHT = 0xFF1F5A4C;
    public static final int ACCENT_ON_DARK = 0xFF9FD3BF;
    private static final int PURE_DARK = 0xFF000000;
    private static final int PURE_WHITE = 0xFFFFFFFF;

    public static final double AA_TEXT = 4.5;
    private static final double SECONDARY_TARGET = 7.0;
    private static final double MUTED_TARGET = 5.0;
    private static final int ACCENT_STEPS = 32;
    public static final class Inks {
        public final int ink, secondary, muted, hairline, chipFill, chipInk, accent;
        /** True when the solved ink is light (white-ish), which on mid-grey can be the opposite of the surface's look. */
        public final boolean lightInk;

        Inks(int ink, int secondary, int muted, int hairline, int chipFill, int chipInk, int accent, boolean lightInk) {
            this.ink = ink;
            this.secondary = secondary;
            this.muted = muted;
            this.hairline = hairline;
            this.chipFill = chipFill;
            this.chipInk = chipInk;
            this.accent = accent;
            this.lightInk = lightInk;
        }
    }

    private CardInk() {}

    public static Inks forSurface(int start, int end) {
        return forSurface(start, end, ACCENT_ON_LIGHT, ACCENT_ON_DARK);
    }

    /**
     * @param accentOnLight accent to try first when the solved ink is dark (a light surface)
     * @param accentOnDark  accent to try first when the solved ink is light (a dark surface)
     */
    public static Inks forSurface(int start, int end, int accentOnLight, int accentOnDark) {
        int ink = pickBody(start, end, prefersLightInk(start, end));
        int secondary = toward(ink, start, end, SECONDARY_TARGET);
        int muted = toward(ink, start, end, MUTED_TARGET);
        // A target that cannot be reached collapses to the body ink; never let the weaker role out-contrast the stronger.
        if (minContrast(muted, start, end) > minContrast(secondary, start, end)) muted = secondary;
        int surface = mix(start, end, 0.5f);
        int hairline = mix(ink, surface, 0.86f);
        // Accent, ripple and dots must follow the ink actually chosen, not the surface's luminance:
        // on mid-grey the readable ink can be the opposite of what the surface "looks" like.
        boolean light = luminance(ink) > .5;
        int accent = accentFor(light ? accentOnDark : accentOnLight, ink, start, end);
        return new Inks(ink, secondary, muted, hairline, chipFillFor(ink, surface), ink, accent, light);
    }

    /**
     * The accent carries small text (the relation strip) and thin marks (progress line, mastery
     * dots), so it has to clear AA on the surface too. A fixed pine/mint only reaches ~1.8:1 on
     * mid-grey. Pull the design accent toward the body ink just far enough to clear AA, which keeps
     * as much of its hue as the surface allows; the ink itself is the floor, so the result is always
     * readable whenever the body ink is.
     *
     * Linear scan rather than bisection: when the accent and the ink sit on opposite sides of the
     * surface's luminance, contrast dips through 1 on the way, and a bisection assuming monotonicity
     * could settle in that dip.
     */
    private static int accentFor(int base, int ink, int a, int b) {
        if (minContrast(base, a, b) >= AA_TEXT) return base;
        for (int step = 1; step <= ACCENT_STEPS; step++) {
            int candidate = mix(base, ink, step / (float) ACCENT_STEPS);
            if (minContrast(candidate, a, b) >= AA_TEXT) return candidate;
        }
        return ink;
    }

    /**
     * True when one ink can clear AA at both gradient ends. Pure black and pure white bracket every
     * other ink, so if either fails, no single text colour can serve both ends and the picker must
     * refuse the pair instead of shipping a card whose headword is unreadable at one end.
     */
    public static boolean readableAtBothEnds(int start, int end) {
        return minContrast(PURE_WHITE, start, end) >= AA_TEXT || minContrast(PURE_DARK, start, end) >= AA_TEXT;
    }

    private static boolean prefersLightInk(int start, int end) {
        return minContrast(INK_LIGHT, start, end) > minContrast(INK_DARK, start, end);
    }

    /**
     * First candidate clearing AA at both ends, in preference order; if none does (an impossible
     * single surface, or a gradient pair {@link #readableAtBothEnds} already refused) returns the
     * highest-contrast one so the result degrades to "least bad" rather than throwing.
     */
    private static int pickBody(int start, int end, boolean preferLight) {
        int[] order = preferLight
            ? new int[]{INK_LIGHT, PURE_WHITE, PURE_DARK, INK_DARK}
            : new int[]{INK_DARK, PURE_DARK, PURE_WHITE, INK_LIGHT};
        int best = order[0];
        double bestContrast = minContrast(best, start, end);
        for (int candidate : order) {
            double c = minContrast(candidate, start, end);
            if (c >= AA_TEXT) return candidate;
            if (c > bestContrast) {
                best = candidate;
                bestContrast = c;
            }
        }
        return best;
    }

    /** Softens {@code ink} toward the surface as far as the contrast target allows; returns ink when unreachable. */
    private static int toward(int ink, int a, int b, double target) {
        if (minContrast(ink, a, b) <= target) return ink;
        int surface = mix(a, b, 0.5f);
        float lo = 0f, hi = 1f;
        int best = ink;
        for (int i = 0; i < 16; i++) {
            float mid = (lo + hi) / 2f;
            int candidate = mix(ink, surface, mid);
            if (minContrast(candidate, a, b) >= target) {
                best = candidate;
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return best;
    }

    /** Tints the surface toward the ink as far as the chip label (drawn in the body ink) stays AA. */
    private static int chipFillFor(int ink, int surface) {
        if (contrast(ink, surface) <= AA_TEXT) return surface;
        float lo = 0f, hi = 1f;
        int best = surface;
        for (int i = 0; i < 16; i++) {
            float mid = (lo + hi) / 2f;
            int candidate = mix(surface, ink, mid);
            if (contrast(ink, candidate) >= AA_TEXT) {
                best = candidate;
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return best;
    }

    public static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1f - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1f - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1f - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    public static double contrast(int a, int b) {
        double l1 = luminance(a), l2 = luminance(b);
        return (Math.max(l1, l2) + .05) / (Math.min(l1, l2) + .05);
    }

    /** Worst-case contrast of one ink against both gradient ends. */
    public static double minContrast(int ink, int a, int b) {
        return Math.min(contrast(ink, a), contrast(ink, b));
    }

    public static double luminance(int c) {
        double[] channels = {((c >> 16) & 255) / 255.0, ((c >> 8) & 255) / 255.0, (c & 255) / 255.0};
        for (int i = 0; i < 3; i++) {
            channels[i] = channels[i] <= .04045 ? channels[i] / 12.92 : Math.pow((channels[i] + .055) / 1.055, 2.4);
        }
        return .2126 * channels[0] + .7152 * channels[1] + .0722 * channels[2];
    }
}
