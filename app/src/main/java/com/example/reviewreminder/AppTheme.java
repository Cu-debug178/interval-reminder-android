package com.example.reviewreminder;

import org.json.JSONObject;

/**
 * Pure-Java global visual style and light/dark strategy model.
 * Separates visual style (six curated palettes) from night-mode policy (system / light / dark),
 * an optional accent override, and the navigation glass mode, so each choice stays orthogonal.
 */
public final class AppTheme {
    public static final String STYLE_PAPER_INK = "paper_ink";
    public static final String STYLE_SOFT_EYE = "soft_eye";
    public static final String STYLE_SLATE_MIST = "slate_mist";
    public static final String STYLE_ROSE_QUARTZ = "rose_quartz";
    public static final String STYLE_OCEAN_BLUE = "ocean_blue";
    public static final String STYLE_GRAPHITE = "graphite";

    public static final String ACCENT_THEME = "theme";
    public static final String ACCENT_PINE = "pine";
    public static final String ACCENT_BLUE = "blue";
    public static final String ACCENT_INDIGO = "indigo";
    public static final String ACCENT_ROSE = "rose";
    public static final String ACCENT_COPPER = "copper";

    public static final String GLASS_ADAPTIVE = "adaptive";
    public static final String GLASS_FROSTED = "frosted";
    public static final String GLASS_SOLID = "solid";

    public static final String NIGHT_SYSTEM = "system";
    public static final String NIGHT_LIGHT = "light";
    public static final String NIGHT_DARK = "dark";

    public static final String PRESET_CLASSIC_PAPER = "classic_paper";
    public static final String PRESET_STACKED_DECK = "stacked_deck";
    public static final String PRESET_QUIET_IMMERSIVE = "quiet_immersive";

    public static final class DesignPreset {
        public final String id, label, summary, styleId, layoutMode, progressStyle;
        DesignPreset(String id, String label, String summary, String styleId, String layoutMode, String progressStyle) {
            this.id = id;
            this.label = label;
            this.summary = summary;
            this.styleId = styleId;
            this.layoutMode = layoutMode;
            this.progressStyle = progressStyle;
        }
    }

    /**
     * Three meaningfully distinct complete in-app design presets.
     * Applying a preset updates visual style, card layout, and progress indicator coherently while
     * preserving the user's orthogonal night-mode policy, custom card backgrounds/quotes/patterns,
     * learning history, and voice settings.
     */
    public static final DesignPreset[] PRESETS = {
        new DesignPreset(
            PRESET_CLASSIC_PAPER,
            "纸墨经典",
            "纸墨清爽 · 经典留边 · 克制细线",
            STYLE_PAPER_INK,
            CardStyle.LAYOUT_CLASSIC,
            CardStyle.PROGRESS_LINE
        ),
        new DesignPreset(
            PRESET_STACKED_DECK,
            "松林叠卡",
            "柔和护眼 · 堆叠卡片（右记/左忘）· 分段刻度",
            STYLE_SOFT_EYE,
            CardStyle.LAYOUT_STACKED,
            CardStyle.PROGRESS_SEGMENTS
        ),
        new DesignPreset(
            PRESET_QUIET_IMMERSIVE,
            "静谧全屏",
            "静谧青灰 · 全屏沉浸 · 紧凑环形",
            STYLE_SLATE_MIST,
            CardStyle.LAYOUT_IMMERSIVE,
            CardStyle.PROGRESS_RING
        )
    };

    public static final class StyleOption {
        public final String id, label, detail;
        public final int lightPreviewBg, lightPreviewAccent, darkPreviewBg, darkPreviewAccent;
        StyleOption(String id, String label, String detail,
                    int lightPreviewBg, int lightPreviewAccent,
                    int darkPreviewBg, int darkPreviewAccent) {
            this.id = id;
            this.label = label;
            this.detail = detail;
            this.lightPreviewBg = lightPreviewBg;
            this.lightPreviewAccent = lightPreviewAccent;
            this.darkPreviewBg = darkPreviewBg;
            this.darkPreviewAccent = darkPreviewAccent;
        }
    }

    public static final StyleOption[] STYLES = {
        new StyleOption(STYLE_PAPER_INK, "纸墨清爽", "暖白宣纸与松墨绿，默认阅读风格",
            0xFFF6F5F1, 0xFF1F5A4C, 0xFF121614, 0xFF74B8A4),
        new StyleOption(STYLE_SOFT_EYE, "柔和护眼", "温润淡苔纸面，降低长时间复习眩光",
            0xFFF2EFE6, 0xFF355C45, 0xFF151813, 0xFF7CB494),
        new StyleOption(STYLE_SLATE_MIST, "静谧青灰", "清透雾灰纸面与黛青强调色",
            0xFFF1F4F6, 0xFF285A70, 0xFF12161A, 0xFF73B2CE),
        new StyleOption(STYLE_ROSE_QUARTZ, "蔷薇暖纸", "微暖粉纸与陶玫色，柔和但不甜腻",
            0xFFF8F3F2, 0xFF965064, 0xFF1C1417, 0xFFE0A4B4),
        new StyleOption(STYLE_OCEAN_BLUE, "海蓝阅读", "清爽雾蓝纸面，适合安静的长时间阅读",
            0xFFF1F5F8, 0xFF2C6285, 0xFF11181F, 0xFF89BDE0),
        new StyleOption(STYLE_GRAPHITE, "石墨极简", "中性灰阶与克制的蓝灰强调",
            0xFFF4F4F3, 0xFF455560, 0xFF141718, 0xFFADC3D1)
    };

    public static final class AccentOption {
        public final String id, label;
        /** Light-mode fill; {@code darkColor} is the same hue lifted until white text reaches 4.5:1. */
        public final int color, darkColor;
        AccentOption(String id, String label, int color, int darkColor) {
            this.id = id; this.label = label; this.color = color; this.darkColor = darkColor;
        }
    }

    public static final AccentOption[] ACCENTS = {
        new AccentOption(ACCENT_THEME, "跟随风格", 0, 0),
        new AccentOption(ACCENT_PINE, "松绿", 0xFF1F5A4C, 0xFF2C7E6B),
        new AccentOption(ACCENT_BLUE, "晴空蓝", 0xFF226596, 0xFF2876AF),
        new AccentOption(ACCENT_INDIGO, "靛青", 0xFF5355A5, 0xFF6466C7),
        new AccentOption(ACCENT_ROSE, "陶玫", 0xFF965064, 0xFFA7596F),
        new AccentOption(ACCENT_COPPER, "赤陶", 0xFF915334, 0xFFA55F3B)
    };

    public static final class Palette {
        public final boolean dark;
        public final int bg, surface, sunk, hairline;
        public final int ink, ink2, ink3;
        public final int primary, primaryPressed, primarySoft, primaryTint, onPrimary;
        public final int danger, dangerSoft, warn, warnSoft, scrim;
        public final int rippleLight, rippleDark, rippleAccent;

        Palette(boolean dark,
                int bg, int surface, int sunk, int hairline,
                int ink, int ink2, int ink3,
                int primary, int primaryPressed, int primarySoft, int primaryTint, int onPrimary,
                int danger, int dangerSoft, int warn, int warnSoft, int scrim,
                int rippleLight, int rippleDark, int rippleAccent) {
            this.dark = dark;
            this.bg = bg;
            this.surface = surface;
            this.sunk = sunk;
            this.hairline = hairline;
            this.ink = ink;
            this.ink2 = ink2;
            this.ink3 = ink3;
            this.primary = primary;
            this.primaryPressed = primaryPressed;
            this.primarySoft = primarySoft;
            this.primaryTint = primaryTint;
            this.onPrimary = onPrimary;
            this.danger = danger;
            this.dangerSoft = dangerSoft;
            this.warn = warn;
            this.warnSoft = warnSoft;
            this.scrim = scrim;
            this.rippleLight = rippleLight;
            this.rippleDark = rippleDark;
            this.rippleAccent = rippleAccent;
        }
    }

    public final String style;
    public final String nightMode;
    public final String accent;
    public final String glassMode;

    public AppTheme(String style, String nightMode) {
        this(style, nightMode, ACCENT_THEME, GLASS_ADAPTIVE);
    }

    public AppTheme(String style, String nightMode, String accent, String glassMode) {
        this.style = normalizeStyle(style);
        this.nightMode = normalizeNightMode(nightMode);
        this.accent = normalizeAccent(accent);
        this.glassMode = normalizeGlassMode(glassMode);
    }

    public static AppTheme defaults() {
        return new AppTheme(STYLE_PAPER_INK, NIGHT_SYSTEM, ACCENT_THEME, GLASS_ADAPTIVE);
    }

    public boolean isDefault() {
        return STYLE_PAPER_INK.equals(style) && NIGHT_SYSTEM.equals(nightMode)
            && ACCENT_THEME.equals(accent) && GLASS_ADAPTIVE.equals(glassMode);
    }

    public AppTheme withStyle(String nextStyle) {
        return new AppTheme(nextStyle, nightMode, accent, glassMode);
    }

    public AppTheme withNightMode(String nextNightMode) {
        return new AppTheme(style, nextNightMode, accent, glassMode);
    }

    public AppTheme withAccent(String nextAccent) {
        return new AppTheme(style, nightMode, nextAccent, glassMode);
    }

    public AppTheme withGlassMode(String nextGlassMode) {
        return new AppTheme(style, nightMode, accent, nextGlassMode);
    }

    public boolean resolveDark(boolean systemNight) {
        if (NIGHT_DARK.equals(nightMode)) return true;
        if (NIGHT_LIGHT.equals(nightMode)) return false;
        return systemNight;
    }

    public Palette palette(boolean systemNight) {
        return withAccent(paletteFor(style, resolveDark(systemNight)), accent, resolveDark(systemNight));
    }

    public static Palette paletteFor(String styleId, boolean dark) {
        String s = normalizeStyle(styleId);
        if (STYLE_ROSE_QUARTZ.equals(s)) {
            return dark ? new Palette(true,
                0xFF1C1417, 0xFF282025, 0xFF372B30, 0xFF493A41,
                0xFFF5ECEF, 0xFFD1BFC7, 0xFFA894A0,
                0xFFC4889A, 0xFFA77185, 0xFF432D37, 0xFFE0A4B4, 0xFF24151B,
                0xFFE7A394, 0xFF442A28, 0xFFE0BD7D, 0xFF3F3325, 0x99130D10,
                0x20F5ECEF, 0x38FFFFFF, 0x30E0A4B4)
                : new Palette(false,
                0xFFF8F3F2, 0xFFFFFCFB, 0xFFEFE4E3, 0xFFE3D4D5,
                0xFF312527, 0xFF66565B, 0xFF78676C,
                0xFF965064, 0xFF7A3E50, 0xFFF3E2E8, 0xFFC08D9F, 0xFFFFFFFF,
                0xFF9E4B37, 0xFFF5E3DE, 0xFF855E1B, 0xFFF6ECD5, 0x66312527,
                0x16312527, 0x38FFFFFF, 0x24965064);
        }
        if (STYLE_OCEAN_BLUE.equals(s)) {
            return dark ? new Palette(true,
                0xFF11181F, 0xFF1A232D, 0xFF25323D, 0xFF34434F,
                0xFFEAF1F6, 0xFFB9C7D4, 0xFF90A2B1,
                0xFF77A7CA, 0xFF5F8EAD, 0xFF263B4B, 0xFF89BDE0, 0xFF101D27,
                0xFFE0A091, 0xFF422A28, 0xFFDFBD7F, 0xFF3C3225, 0x990A1016,
                0x20EAF1F6, 0x38FFFFFF, 0x3089BDE0)
                : new Palette(false,
                0xFFF1F5F8, 0xFFFBFDFE, 0xFFE3EBF1, 0xFFD4DFE7,
                0xFF1B2933, 0xFF4F616E, 0xFF61727E,
                0xFF2C6285, 0xFF204E6C, 0xFFE0EDF5, 0xFF89ADC4, 0xFFFFFFFF,
                0xFF9E4B37, 0xFFF5E3DE, 0xFF855E1B, 0xFFF6ECD5, 0x661B2933,
                0x161B2933, 0x38FFFFFF, 0x242C6285);
        }
        if (STYLE_GRAPHITE.equals(s)) {
            return dark ? new Palette(true,
                0xFF141718, 0xFF1E2325, 0xFF2A3033, 0xFF3A4347,
                0xFFF0F2F2, 0xFFC0C9CC, 0xFF96A3A8,
                0xFF91A9B7, 0xFF77919F, 0xFF303F48, 0xFFADC3D1, 0xFF152026,
                0xFFE0A091, 0xFF422A28, 0xFFDFBD7F, 0xFF3C3225, 0x990C1012,
                0x20F0F2F2, 0x38FFFFFF, 0x30ADC3D1)
                : new Palette(false,
                0xFFF4F4F3, 0xFFFCFCFB, 0xFFE8E9E7, 0xFFD8DBD9,
                0xFF24292B, 0xFF586165, 0xFF687175,
                0xFF455560, 0xFF35434C, 0xFFE3E9ED, 0xFF91A6B1, 0xFFFFFFFF,
                0xFF9E4B37, 0xFFF5E3DE, 0xFF855E1B, 0xFFF6ECD5, 0x6624292B,
                0x1624292B, 0x38FFFFFF, 0x24455560);
        }
        if (STYLE_SOFT_EYE.equals(s)) {
            if (dark) {
                return new Palette(true,
                    0xFF151813, 0xFF1E221B, 0xFF282D24, 0xFF343B2F,
                    0xFFEFECE2, 0xFFBEBCAE, 0xFF959484,
                    0xFF417D5B, 0xFF356A4C, 0xFF24342A, 0xFF7CB494, 0xFFFFFFFF,
                    0xFFD47056, 0xFF3B241E, 0xFFD9A84E, 0xFF372E1B, 0x990A0C09,
                    0x20EFECE2, 0x38FFFFFF, 0x307CB494);
            }
            return new Palette(false,
                0xFFF2EFE6, 0xFFFAF7F0, 0xFFE8E3D5, 0xFFDCD6C5,
                0xFF22261E, 0xFF52594B, 0xFF676E60,
                0xFF355C45, 0xFF2A4B37, 0xFFE2ECE3, 0xFF6F9A7E, 0xFFFFFFFF,
                0xFFA34732, 0xFFF4E4DD, 0xFF835B16, 0xFFF5EBCE, 0x66171A15,
                0x1622261E, 0x38FFFFFF, 0x24355C45);
        }
        if (STYLE_SLATE_MIST.equals(s)) {
            if (dark) {
                return new Palette(true,
                    0xFF12161A, 0xFF1B2127, 0xFF242C34, 0xFF303B45,
                    0xFFEDF2F6, 0xFFB2C0CB, 0xFF8A98A4,
                    0xFF347490, 0xFF2A6179, 0xFF1E323D, 0xFF73B2CE, 0xFFFFFFFF,
                    0xFFD46A5E, 0xFF3B2321, 0xFFD6A44C, 0xFF362D1B, 0x99090C0F,
                    0x20EDF2F6, 0x38FFFFFF, 0x3073B2CE);
            }
            return new Palette(false,
                0xFFF1F4F6, 0xFFFFFFFF, 0xFFE6ECEF, 0xFFD9E1E6,
                0xFF182127, 0xFF4D5B65, 0xFF64727C,
                0xFF285A70, 0xFF1F495C, 0xFFE1EEF4, 0xFF6897AE, 0xFFFFFFFF,
                0xFFA8443A, 0xFFF6E6E4, 0xFF855D16, 0xFFF6ECD8, 0x6612161A,
                0x16182127, 0x38FFFFFF, 0x24285A70);
        }
        // Default: paper_ink
        if (dark) {
            return new Palette(true,
                0xFF121614, 0xFF1B211F, 0xFF242C29, 0xFF2F3935,
                0xFFF1F4F2, 0xFFB7C2BD, 0xFF8B9892,
                0xFF2D7A67, 0xFF236454, 0xFF1D332D, 0xFF74B8A4, 0xFFFFFFFF,
                0xFFD46A52, 0xFF3B241E, 0xFFD8A64B, 0xFF372E1B, 0x990A0D0C,
                0x20F1F4F2, 0x38FFFFFF, 0x3074B8A4);
        }
        return new Palette(false,
            0xFFF6F5F1, 0xFFFFFFFF, 0xFFEFEEE9, 0xFFE6E4DE,
            0xFF1B2220, 0xFF525B57, 0xFF6A726E,
            0xFF1F5A4C, 0xFF184A3E, 0xFFE4EEE9, 0xFF6E9C8F, 0xFFFFFFFF,
            0xFFA6442E, 0xFFF6E8E3, 0xFF8A5F17, 0xFFF7EEDB, 0x66141A18,
            0x161B2220, 0x38FFFFFF, 0x241F5A4C);
    }

    public static Palette withAccent(Palette base, String accentId, boolean dark) {
        String id = normalizeAccent(accentId);
        if (ACCENT_THEME.equals(id)) return base;
        AccentOption a = findAccent(id);
        int color = dark ? a.darkColor : a.color;
        int pressed = mix(color, 0xFF000000, .16f);
        // Soft/tint ratios mirror the curated palettes so an accent override looks native, not bolted on.
        int soft = dark ? mix(color, base.bg, .72f) : mix(color, 0xFFFFFFFF, .88f);
        int tint = dark ? mix(color, 0xFFFFFFFF, .42f) : mix(color, base.bg, .40f);
        int text = dark ? tint : color;
        if (dark && contrast(text, soft) < 4.5) text = 0xFFF5F5F5;
        return new Palette(base.dark, base.bg, base.surface, base.sunk, base.hairline,
            base.ink, base.ink2, base.ink3, color, pressed, soft, tint,
            0xFFFFFFFF, base.danger, base.dangerSoft,
            base.warn, base.warnSoft, base.scrim, base.rippleLight,
            base.rippleDark, dark ? 0x30FFFFFF : (color & 0x00FFFFFF) | 0x24000000);
    }

    private static int mix(int a, int b, float amount) {
        int r = Math.round(((a >> 16) & 255) * (1f - amount) + ((b >> 16) & 255) * amount);
        int g = Math.round(((a >> 8) & 255) * (1f - amount) + ((b >> 8) & 255) * amount);
        int bl = Math.round((a & 255) * (1f - amount) + (b & 255) * amount);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static double luminance(int c) {
        double[] channels = {((c >> 16) & 255) / 255.0, ((c >> 8) & 255) / 255.0, (c & 255) / 255.0};
        for (int i = 0; i < 3; i++) channels[i] = channels[i] <= .04045 ? channels[i] / 12.92 : Math.pow((channels[i] + .055) / 1.055, 2.4);
        return .2126 * channels[0] + .7152 * channels[1] + .0722 * channels[2];
    }

    static double contrast(int a, int b) {
        double l1 = luminance(a), l2 = luminance(b);
        return (Math.max(l1, l2) + .05) / (Math.min(l1, l2) + .05);
    }

    public static AccentOption findAccent(String id) {
        String norm = normalizeAccent(id);
        for (AccentOption option : ACCENTS) if (option.id.equals(norm)) return option;
        return ACCENTS[0];
    }

    public static StyleOption findStyle(String id) {
        String norm = normalizeStyle(id);
        for (StyleOption opt : STYLES) {
            if (opt.id.equals(norm)) return opt;
        }
        return STYLES[0];
    }

    public static DesignPreset findPreset(String id) {
        if (id != null) {
            for (DesignPreset p : PRESETS) {
                if (p.id.equals(id)) return p;
            }
        }
        return PRESETS[0];
    }

    /** Returns the active complete preset ID if theme + card layout/progress match one, or "". */
    public static String matchingPreset(AppTheme theme, CardStyle card) {
        AppTheme t = theme == null ? defaults() : theme;
        CardStyle c = card == null ? CardStyle.defaults() : card;
        for (DesignPreset p : PRESETS) {
            if (p.styleId.equals(t.style) && p.layoutMode.equals(c.layoutMode) && p.progressStyle.equals(c.progressStyle)) {
                return p.id;
            }
        }
        return "";
    }

    /** Applies a complete preset to AppTheme while keeping the user's nightMode untouched. */
    public AppTheme applyPreset(String presetId) {
        DesignPreset p = findPreset(presetId);
        return withStyle(p.styleId);
    }

    /** Applies a complete preset's layout & progress to CardStyle while preserving all custom backgrounds/quotes/patterns/images. */
    public static CardStyle applyPresetToCard(CardStyle current, String presetId) {
        CardStyle base = current == null ? CardStyle.defaults() : current;
        DesignPreset p = findPreset(presetId);
        return base.withLayoutMode(p.layoutMode).withProgressStyle(p.progressStyle);
    }

    public static String nightLabel(String mode) {
        String norm = normalizeNightMode(mode);
        if (NIGHT_LIGHT.equals(norm)) return "始终浅色";
        if (NIGHT_DARK.equals(norm)) return "始终深色";
        return "跟随系统";
    }

    public String summary() {
        String result = findStyle(style).label + " · " + nightLabel(nightMode);
        if (!ACCENT_THEME.equals(accent)) result += " · " + findAccent(accent).label;
        return result;
    }

    public JSONObject toJson() throws Exception {
        return new JSONObject()
            .put("style", style)
            .put("nightMode", nightMode)
            .put("accent", accent)
            .put("glassMode", glassMode);
    }

    public static AppTheme fromJson(JSONObject obj) {
        if (obj == null) return defaults();
        return new AppTheme(
            obj.optString("style", STYLE_PAPER_INK),
            obj.optString("nightMode", NIGHT_SYSTEM),
            obj.optString("accent", ACCENT_THEME),
            obj.optString("glassMode", GLASS_ADAPTIVE)
        );
    }

    public static AppTheme fromJsonString(String raw) {
        if (raw == null || raw.trim().isEmpty()) return defaults();
        try {
            return fromJson(new JSONObject(raw));
        } catch (Exception ignored) {
            return defaults();
        }
    }

    public static String normalizeStyle(String value) {
        for (StyleOption option : STYLES) if (option.id.equals(value)) return value;
        return STYLE_PAPER_INK;
    }

    public static String normalizeNightMode(String value) {
        if (NIGHT_LIGHT.equals(value) || NIGHT_DARK.equals(value)) return value;
        return NIGHT_SYSTEM;
    }

    public static String normalizeAccent(String value) {
        for (AccentOption option : ACCENTS) if (option.id.equals(value)) return value;
        return ACCENT_THEME;
    }

    public static String normalizeGlassMode(String value) {
        if (GLASS_FROSTED.equals(value) || GLASS_SOLID.equals(value)) return value;
        return GLASS_ADAPTIVE;
    }

    public static String glassLabel(String mode) {
        String norm = normalizeGlassMode(mode);
        if (GLASS_FROSTED.equals(norm)) return "磨砂玻璃";
        if (GLASS_SOLID.equals(norm)) return "不透明";
        return "自适应";
    }

    public static String accentLabel(String id) {
        return findAccent(id).label;
    }

    @Override public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AppTheme)) return false;
        AppTheme other = (AppTheme) o;
        return style.equals(other.style) && nightMode.equals(other.nightMode)
            && accent.equals(other.accent) && glassMode.equals(other.glassMode);
    }

    @Override public int hashCode() {
        int h = 31 * style.hashCode() + nightMode.hashCode();
        h = 31 * h + accent.hashCode();
        return 31 * h + glassMode.hashCode();
    }
}
