import com.example.reviewreminder.AppTheme;
import com.example.reviewreminder.CardStyle;

public final class AppThemeTest {
    private static int checks;

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    private static double relLum(int argb) {
        double r = ((argb >> 16) & 0xFF) / 255.0;
        double g = ((argb >> 8) & 0xFF) / 255.0;
        double b = (argb & 0xFF) / 255.0;
        r = r <= 0.03928 ? r / 12.92 : Math.pow((r + 0.055) / 1.055, 2.4);
        g = g <= 0.03928 ? g / 12.92 : Math.pow((g + 0.055) / 1.055, 2.4);
        b = b <= 0.03928 ? b / 12.92 : Math.pow((b + 0.055) / 1.055, 2.4);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double contrast(int c1, int c2) {
        double l1 = relLum(c1), l2 = relLum(c2);
        if (l1 < l2) { double t = l1; l1 = l2; l2 = t; }
        return (l1 + 0.05) / (l2 + 0.05);
    }

    public static void main(String[] args) throws Exception {
        // 1. Defaults & normalization
        AppTheme def = AppTheme.defaults();
        check(def.isDefault(), "defaults() is default");
        check(AppTheme.STYLE_PAPER_INK.equals(def.style), "default style is paper_ink");
        check(AppTheme.NIGHT_LIGHT.equals(def.nightMode), "default nightMode is light");
        check(AppTheme.GLASS_FROSTED.equals(def.glassMode), "default glass is frosted");
        check(!def.resolveDark(true), "default stays light under system night");
        check(!def.withNightMode(AppTheme.NIGHT_SYSTEM).resolveDark(false) && def.withNightMode(AppTheme.NIGHT_SYSTEM).resolveDark(true), "system mode follows system night flag");

        AppTheme lightForced = def.withNightMode(AppTheme.NIGHT_LIGHT);
        check(!lightForced.resolveDark(true) && !lightForced.resolveDark(false), "light mode stays light regardless of system");

        AppTheme darkForced = def.withNightMode(AppTheme.NIGHT_DARK);
        check(darkForced.resolveDark(false) && darkForced.resolveDark(true), "dark mode stays dark regardless of system");

        AppTheme invalid = new AppTheme("neon_rainbow", "midnight");
        check(invalid.isDefault(), "invalid style and nightMode fall back to defaults");

        // 2. JSON round-trip & corrupt recovery
        AppTheme eyeDark = def.withStyle(AppTheme.STYLE_ROSE_QUARTZ).withNightMode(AppTheme.NIGHT_DARK);
        String json = eyeDark.toJson().toString();
        AppTheme restored = AppTheme.fromJsonString(json);
        check(eyeDark.equals(restored), "AppTheme JSON round-trip preserves style and nightMode");
        check(AppTheme.fromJsonString("{bad").isDefault(), "corrupt AppTheme JSON recovers to defaults");
        check(AppTheme.fromJsonString("").isDefault(), "empty AppTheme JSON recovers to defaults");
        check(AppTheme.fromJsonString("{\"style\":\"paper_ink\",\"nightMode\":\"system\",\"accent\":\"theme\",\"glassMode\":\"adaptive\"}").isDefault(),
            "untouched old defaults migrate to new light/frosted default");
        check(AppTheme.STYLE_PAPER_INK.equals(new AppTheme("soft_eye", "light").style), "removed style falls back to paper_ink");

        // 3. All curated palettes (4 styles × light/dark) meet WCAG 2.2 AA contrast thresholds
        check(AppTheme.STYLES.length == 4, "exposes 4 curated visual styles");
        for (AppTheme.StyleOption opt : AppTheme.STYLES) {
            for (boolean dark : new boolean[]{false, true}) {
                AppTheme.Palette p = AppTheme.paletteFor(opt.id, dark);
                String tag = opt.id + "/" + (dark ? "dark" : "light");
                check(p.dark == dark, tag + " dark flag matches");
                check(contrast(p.ink, p.bg) >= 4.5, tag + " INK/BG >= 4.5");
                check(contrast(p.ink, p.surface) >= 4.5, tag + " INK/SURFACE >= 4.5");
                check(contrast(p.ink2, p.bg) >= 4.5, tag + " INK_2/BG >= 4.5");
                check(contrast(p.ink2, p.surface) >= 4.5, tag + " INK_2/SURFACE >= 4.5");
                check(contrast(p.ink3, p.surface) >= 4.5, tag + " INK_3/SURFACE >= 4.5");
                check(contrast(p.onPrimary, p.primary) >= 4.5, tag + " ON_PRIMARY/PRIMARY >= 4.5");
                check(contrast(p.primary, p.surface) >= 3.0, tag + " PRIMARY/SURFACE >= 3.0");
                check(contrast(p.danger, p.surface) >= 3.0, tag + " DANGER/SURFACE >= 3.0");
                int accentText = dark ? p.primaryTint : p.primary;
                check(contrast(accentText, p.primarySoft) >= 4.5, tag + " ACCENT_TEXT/PRIMARY_SOFT >= 4.5");
            }
        }

        // 3b. Accent overrides stay legible on every curated surface, in both light and dark
        check(AppTheme.ACCENTS.length == 4, "exposes theme-follow plus 3 accent overrides");
        for (AppTheme.AccentOption accent : AppTheme.ACCENTS) {
            if (AppTheme.ACCENT_THEME.equals(accent.id)) continue;
            for (AppTheme.StyleOption opt : AppTheme.STYLES) {
                for (boolean dark : new boolean[]{false, true}) {
                    AppTheme.Palette p = AppTheme.withAccent(AppTheme.paletteFor(opt.id, dark), accent.id, dark);
                    String tag = accent.id + "@" + opt.id + "/" + (dark ? "dark" : "light");
                    check(contrast(p.onPrimary, p.primary) >= 4.5, tag + " ON_PRIMARY/PRIMARY >= 4.5");
                    check(contrast(p.primary, p.surface) >= 3.0, tag + " PRIMARY/SURFACE >= 3.0");
                    check(contrast(p.primary, p.bg) >= 3.0, tag + " PRIMARY/BG >= 3.0");
                    // Pressed is a slight darkening, not a second colour: readable as the same accent, yet distinguishable.
                    check(contrast(p.primaryPressed, p.primary) > 1.15 && contrast(p.primaryPressed, p.primary) < 1.6,
                        tag + " pressed state is a slight, visible darkening of primary");
                    int accentText = dark ? p.primaryTint : p.primary;
                    check(contrast(accentText, p.primarySoft) >= 4.5, tag + " ACCENT_TEXT/PRIMARY_SOFT >= 4.5");
                }
            }
        }

        // 3c. Accent / glass mode are orthogonal to style, survive JSON, and reject unknown values
        AppTheme accented = def.withAccent(AppTheme.ACCENT_BLUE).withGlassMode(AppTheme.GLASS_SOLID);
        check(AppTheme.ACCENT_BLUE.equals(accented.accent) && AppTheme.GLASS_SOLID.equals(accented.glassMode), "accent and glass mode stored");
        check(!accented.isDefault(), "accent override makes the theme non-default");
        check(accented.equals(AppTheme.fromJsonString(accented.toJson().toString())), "accent + glass mode round-trip");
        check(!accented.equals(def.withAccent(AppTheme.ACCENT_BLUE)), "glass mode participates in equality");
        AppTheme garbage = new AppTheme(AppTheme.STYLE_GRAPHITE, AppTheme.NIGHT_DARK, "neon", "mirror");
        check(AppTheme.ACCENT_THEME.equals(garbage.accent) && AppTheme.GLASS_ADAPTIVE.equals(garbage.glassMode), "unknown accent/glass fall back");
        check(AppTheme.STYLE_GRAPHITE.equals(garbage.style) && AppTheme.NIGHT_DARK.equals(garbage.nightMode), "unknown accent does not disturb style/nightMode");
        AppTheme follow = new AppTheme(AppTheme.STYLE_OCEAN_BLUE, AppTheme.NIGHT_LIGHT);
        check(AppTheme.ACCENT_THEME.equals(follow.accent) && AppTheme.GLASS_FROSTED.equals(follow.glassMode), "two-arg constructor keeps defaults for new fields");
        check(follow.palette(false).primary == AppTheme.paletteFor(AppTheme.STYLE_OCEAN_BLUE, false).primary, "theme-follow accent returns the base palette untouched");
        check("石墨极简 · 始终深色".equals(garbage.summary()), "summary names style and night mode");
        check("石墨极简 · 始终深色 · 晴空蓝".equals(garbage.withAccent(AppTheme.ACCENT_BLUE).summary()), "summary appends accent label when overridden");
        check("不透明".equals(AppTheme.glassLabel(AppTheme.GLASS_SOLID)) && "自适应".equals(AppTheme.glassLabel("nonsense")), "glass labels with fallback");

        // 4. Explicit priority between global theme and custom CardStyle
        CardStyle defaultCard = CardStyle.defaults();
        check(!defaultCard.hasCustomBackground(), "default card has no custom background");
        check(defaultCard.isDarkSurface(darkForced.resolveDark(false)), "default card follows global dark mode");
        check(!defaultCard.isDarkSurface(lightForced.resolveDark(true)), "default card follows global light mode");

        CardStyle lightCustomCard = CardStyle.defaults().withSolid("warm_linen").withBottomQuote("保持节奏", "");
        check(lightCustomCard.hasCustomBackground(), "solid preset is custom background");
        check(!lightCustomCard.isDarkSurface(darkForced.resolveDark(false)), "explicit light solid preset preserved under global dark mode");

        CardStyle photoCard = CardStyle.defaults().withBackgroundImage("bg_sample.jpg");
        check(photoCard.isDarkSurface(lightForced.resolveDark(false)), "photo card preserves dark legibility surface under global light mode");

        // 5. Complete in-app design presets preserve nightMode and custom card media/quotes/patterns
        check(AppTheme.PRESETS.length == 3, "exposes 3 distinct complete design presets");
        check(AppTheme.PRESET_CLASSIC_PAPER.equals(AppTheme.matchingPreset(AppTheme.defaults(), CardStyle.defaults())),
            "default theme + card matches classic_paper preset");
        CardStyle customPhotoQuote = CardStyle.defaults()
            .withBackgroundImage("bg_user123.jpg")
            .withImageCrop(CardStyle.CROP_TOP)
            .withOverlayAlpha(55)
            .withBottomQuote("保持每天一小步", "笔记");
        AppTheme darkCustom = AppTheme.defaults().withNightMode(AppTheme.NIGHT_DARK);

        AppTheme afterStackedTheme = darkCustom.applyPreset(AppTheme.PRESET_STACKED_DECK);
        CardStyle afterStackedCard = AppTheme.applyPresetToCard(customPhotoQuote, AppTheme.PRESET_STACKED_DECK);
        check(AppTheme.STYLE_OCEAN_BLUE.equals(afterStackedTheme.style) && AppTheme.NIGHT_DARK.equals(afterStackedTheme.nightMode),
            "applying stacked_deck preset updates visual style while preserving nightMode");
        check(afterStackedCard.isStackedLayout() && CardStyle.PROGRESS_SEGMENTS.equals(afterStackedCard.progressStyle),
            "applying stacked_deck preset sets stacked layout and segmented progress");
        check(CardStyle.BG_IMAGE.equals(afterStackedCard.backgroundMode)
            && "bg_user123.jpg".equals(afterStackedCard.backgroundImage)
            && CardStyle.CROP_TOP.equals(afterStackedCard.imageCrop)
            && afterStackedCard.overlayAlpha == 55
            && CardStyle.BOTTOM_QUOTE.equals(afterStackedCard.bottomMode)
            && "保持每天一小步".equals(afterStackedCard.quoteText)
            && "笔记".equals(afterStackedCard.quoteCredit),
            "applying stacked_deck preset preserves user photo, crop, overlay, and quote");
        check(AppTheme.PRESET_STACKED_DECK.equals(AppTheme.matchingPreset(afterStackedTheme, afterStackedCard)),
            "matchingPreset detects stacked_deck even when user keeps custom photo/quote");

        AppTheme afterImmersiveTheme = afterStackedTheme.applyPreset(AppTheme.PRESET_QUIET_IMMERSIVE);
        CardStyle afterImmersiveCard = AppTheme.applyPresetToCard(afterStackedCard, AppTheme.PRESET_QUIET_IMMERSIVE);
        check(AppTheme.STYLE_GRAPHITE.equals(afterImmersiveTheme.style)
            && AppTheme.NIGHT_DARK.equals(afterImmersiveTheme.nightMode)
            && afterImmersiveCard.isImmersiveLayout()
            && CardStyle.PROGRESS_RING.equals(afterImmersiveCard.progressStyle)
            && "bg_user123.jpg".equals(afterImmersiveCard.backgroundImage)
            && "保持每天一小步".equals(afterImmersiveCard.quoteText),
            "switching stacked_deck -> quiet_immersive preserves nightMode and custom photo/quote");

        System.out.println("AppThemeTest: " + checks + " checks passed");
    }
}
