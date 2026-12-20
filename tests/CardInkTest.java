import com.example.reviewreminder.CardInk;

/** Verifies the free-colour ink solver: AA everywhere, role ordering, and gradient readability. */
public final class CardInkTest {
    private static int checks;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    private static int grey(int v) { return 0xFF000000 | (v << 16) | (v << 8) | v; }

    private static int hsv(int h, int s, int v) {
        float hf = (h % 360) / 60f, sf = s / 255f, vf = v / 255f;
        int i = (int) Math.floor(hf), f = Math.round((hf - i) * 255);
        int p = Math.round(vf * (1 - sf) * 255);
        int q = Math.round(vf * (1 - sf * f / 255f) * 255);
        int t = Math.round(vf * (1 - sf * (1 - f / 255f)) * 255);
        int vv = Math.round(vf * 255);
        switch (i % 6) {
            case 0: return 0xFF000000 | (vv << 16) | (t << 8) | p;
            case 1: return 0xFF000000 | (q << 16) | (vv << 8) | p;
            case 2: return 0xFF000000 | (p << 16) | (vv << 8) | t;
            case 3: return 0xFF000000 | (p << 16) | (q << 8) | vv;
            case 4: return 0xFF000000 | (t << 16) | (p << 8) | vv;
            default: return 0xFF000000 | (vv << 16) | (p << 8) | q;
        }
    }

    private static void assertReadable(int start, int end, String what) {
        CardInk.Inks k = CardInk.forSurface(start, end);
        double body = CardInk.minContrast(k.ink, start, end);
        double secondary = CardInk.minContrast(k.secondary, start, end);
        double muted = CardInk.minContrast(k.muted, start, end);
        check(body >= CardInk.AA_TEXT, what + " body ink clears AA (" + body + ")");
        check(secondary >= CardInk.AA_TEXT, what + " secondary ink clears AA (" + secondary + ")");
        check(muted >= CardInk.AA_TEXT, what + " muted ink clears AA (" + muted + ")");
        check(secondary <= body + 1e-9, what + " secondary never out-contrasts body");
        check(muted <= secondary + 1e-9, what + " muted never out-contrasts secondary");
        check(CardInk.contrast(k.ink, k.chipFill) >= CardInk.AA_TEXT, what + " chip label clears AA on its fill");
        check(k.lightInk == (CardInk.luminance(k.ink) > .5), what + " lightInk follows the chosen ink");
        check(k.chipInk == k.ink, what + " chip label uses the body ink");
        // The accent carries small text (relation strip) and thin marks, so it has the same floor.
        double accent = CardInk.minContrast(k.accent, start, end);
        check(accent >= CardInk.AA_TEXT, what + " accent clears AA (" + accent + ")");
        check(accent <= body + 1e-9, what + " accent never out-contrasts body");
    }

    public static void main(String[] args) {
        // 1. Curated extremes keep their design ink
        CardInk.Inks onPaper = CardInk.forSurface(0xFFFFFFFF, 0xFFFFFFFF);
        check(onPaper.ink == CardInk.INK_DARK && !onPaper.lightInk, "white paper uses the dark design ink");
        CardInk.Inks onNight = CardInk.forSurface(0xFF1C2220, 0xFF1C2220);
        check(onNight.ink == CardInk.INK_LIGHT && onNight.lightInk, "night paper uses the light design ink");

        // 2. Every grey: the hard zone is mid-grey, where the design inks alone are not enough
        for (int v = 0; v <= 255; v++) assertReadable(grey(v), grey(v), "grey " + v);
        check(CardInk.forSurface(0xFF777777, 0xFF777777).ink == 0xFF000000,
            "mid-grey picks pure black, the only ink that clears AA there");
        check(CardInk.contrast(0xFFFFFFFF, 0xFF777777) < CardInk.AA_TEXT,
            "pure white is below AA on #777777, so the fallback is load-bearing");

        // 3. Saturated colours at every hue / saturation / value step
        for (int h = 0; h < 360; h += 5) {
            for (int s = 0; s <= 255; s += 51) {
                for (int v = 0; v <= 255; v += 51) {
                    int c = hsv(h, s, v);
                    assertReadable(c, c, "hsv " + h + "/" + s + "/" + v);
                }
            }
        }

        // 4. Two-colour gradients: readable pairs are solved against the worse end
        int readablePairs = 0;
        for (int a = 0; a <= 255; a += 3) {
            for (int b = 0; b <= 255; b += 3) {
                if (!CardInk.readableAtBothEnds(grey(a), grey(b))) continue;
                assertReadable(grey(a), grey(b), "pair " + a + "/" + b);
                readablePairs++;
            }
        }
        check(readablePairs > 3000, "a substantial share of grey pairs is readable (" + readablePairs + ")");

        // 5. A pair no single ink can serve is refused rather than rendered unreadable
        check(!CardInk.readableAtBothEnds(0xFF101010, 0xFFF0F0F0), "near-black to near-white is refused");
        check(CardInk.readableAtBothEnds(0xFFF8F4EC, 0xFFE2ECE7), "two pale ends are accepted");
        check(CardInk.readableAtBothEnds(0xFF212E2A, 0xFF18211E), "two dark ends are accepted");
        CardInk.Inks pale = CardInk.forSurface(0xFFF8F4EC, 0xFFE2ECE7);
        check(CardInk.minContrast(pale.ink, 0xFFF8F4EC, 0xFFE2ECE7)
            == Math.min(CardInk.contrast(pale.ink, 0xFFF8F4EC), CardInk.contrast(pale.ink, 0xFFE2ECE7)),
            "gradient ink is solved against the worse end");

        // 6. Solver plumbing
        check(CardInk.mix(0xFF000000, 0xFFFFFFFF, 0f) == 0xFF000000 && CardInk.mix(0xFF000000, 0xFFFFFFFF, 1f) == 0xFFFFFFFF,
            "mix endpoints are exact");
        check(CardInk.luminance(0xFFFFFFFF) > .99 && CardInk.luminance(0xFF000000) < .01, "luminance endpoints");
        check(CardInk.contrast(0xFF000000, 0xFFFFFFFF) > 20, "black on white is maximal contrast");

        System.out.println("CardInkTest: " + checks + " checks passed");
    }
}
