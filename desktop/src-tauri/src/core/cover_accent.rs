use crate::core::color::{self, AA};
use crate::core::tones::{at_tone, tone};

pub const SAMPLE_SIZE: u32 = 32;
const HUE_BINS: usize = 24;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct AccentScheme {
    pub primary: [u8; 3],
    pub on_primary: [u8; 3],
    pub primary_container: [u8; 3],
    pub on_primary_container: [u8; 3],
}

fn color_to_hsv(r: u8, g: u8, b: u8) -> [f32; 3] {
    let (r, g, b) = (i32::from(r), i32::from(g), i32::from(b));
    let min = r.min(g).min(b);
    let max = r.max(g).max(b);
    let delta = max - min;
    let v = max as f32 / 255.0;
    if delta == 0 {
        return [0.0, 0.0, v];
    }
    let s = delta as f32 / max as f32;
    let h = if r == max {
        (g - b) as f32 / delta as f32
    } else if g == max {
        2.0 + (b - r) as f32 / delta as f32
    } else {
        4.0 + (r - g) as f32 / delta as f32
    };
    let h = h * 60.0;
    [if h < 0.0 { h + 360.0 } else { h }, s, v]
}

fn compose_channel(v: f32) -> u8 {
    (v.clamp(0.0, 1.0) * 255.0 + 0.5) as u8
}

pub fn dominant_color(pixels: &[[u8; 4]]) -> Option<[u8; 3]> {
    let mut weight = [0f32; HUE_BINS];
    let mut rgb = [[0f32; 3]; HUE_BINS];
    for &[r, g, b, a] in pixels {
        if a < 200 {
            continue;
        }
        let [h, s, v] = color_to_hsv(r, g, b);
        if s < 0.3 || v < 0.25 {
            continue;
        }
        let w = s * v;
        let bin = ((h / 360.0 * HUE_BINS as f32) as usize) % HUE_BINS;
        weight[bin] += w;
        rgb[bin][0] += f32::from(r) * w;
        rgb[bin][1] += f32::from(g) * w;
        rgb[bin][2] += f32::from(b) * w;
    }
    let best = (0..HUE_BINS).fold(0, |best, i| if weight[i] > weight[best] { i } else { best });
    if weight[best] < 1.0 {
        return None;
    }
    Some(rgb[best].map(|c| compose_channel(c / weight[best] / 255.0)))
}

pub fn create_scaled_bitmap(rgba: &[u8], width: u32, height: u32, size: u32) -> Vec<[u8; 4]> {
    let (w, h) = (width as usize, height as usize);
    if w == 0 || h == 0 || rgba.len() < w * h * 4 {
        return Vec::new();
    }
    let px = |x: usize, y: usize, c: usize| f32::from(rgba[(y * w + x) * 4 + c]);
    let taps = |out: u32, len: usize| {
        let s = ((out as f32 + 0.5) * len as f32 / size as f32 - 0.5).clamp(0.0, (len - 1) as f32);
        let lo = s.floor() as usize;
        (lo, (lo + 1).min(len - 1), s - lo as f32)
    };
    let mut out = Vec::with_capacity((size * size) as usize);
    for y in 0..size {
        let (y0, y1, fy) = taps(y, h);
        for x in 0..size {
            let (x0, x1, fx) = taps(x, w);
            out.push(std::array::from_fn(|c| {
                let top = px(x0, y0, c) * (1.0 - fx) + px(x1, y0, c) * fx;
                let bottom = px(x0, y1, c) * (1.0 - fx) + px(x1, y1, c) * fx;
                (top * (1.0 - fy) + bottom * fy + 0.5) as u8
            }));
        }
    }
    out
}

fn contrast_safe_accent(accent: [u8; 3], background: [u8; 3]) -> [u8; 3] {
    color::to_rgb(color::legible(color::to_lab(accent), &[color::to_lab(background)], AA))
}

fn calculate_contrast(a: [u8; 3], b: [u8; 3]) -> f64 {
    let lum = |c: [u8; 3]| color::luminance_of_encoded(c.map(|v| f64::from(v) / 255.0));
    color::ratio_of_luminances(lum(a), lum(b))
}

fn readable_on(color: [u8; 3]) -> [u8; 3] {
    const WHITE: [u8; 3] = [255, 255, 255];
    const BLACK: [u8; 3] = [0, 0, 0];
    if calculate_contrast(WHITE, color) >= calculate_contrast(BLACK, color) {
        WHITE
    } else {
        BLACK
    }
}

fn with_accent(accent: [u8; 3], background: [u8; 3]) -> AccentScheme {
    let dark = tone(background) < 50.0;
    AccentScheme {
        primary: accent,
        on_primary: readable_on(accent),
        primary_container: at_tone(accent, if dark { 30.0 } else { 90.0 }, f64::MAX),
        on_primary_container: at_tone(accent, if dark { 90.0 } else { 10.0 }, f64::MAX),
    }
}

pub fn accent_scheme(accent: [u8; 3], background: [u8; 3]) -> AccentScheme {
    with_accent(contrast_safe_accent(accent, background), background)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::core::color::parse_hex;
    use crate::core::color::tests::{wcag, Lcg};
    use crate::core::theme;
    use serde::{Deserialize, Serialize};
    use std::path::{Path, PathBuf};

    fn theme_backgrounds() -> Vec<(String, [u8; 3])> {
        let mut found: Vec<(String, [u8; 3])> = theme::variants()
            .into_iter()
            .filter(|v| !v.name.ends_with("-black"))
            .filter_map(|v| Some((v.name, parse_hex(v.base[0])?)))
            .collect();
        found.extend(parse_hex(theme::PURE_BLACK[0]).map(|bg| ("pure-black".to_owned(), bg)));
        found
    }

    #[test]
    fn every_theme_background_is_found() {
        let found = theme_backgrounds();
        assert_eq!(found.len(), 19, "{found:?}");
        assert_eq!(found.iter().filter(|(n, _)| n.ends_with("-light")).count(), 9);
    }

    fn sweep() -> Vec<[u8; 3]> {
        let mut colours = Vec::new();
        for h in (0..360).step_by(10) {
            for (l, c) in [(0.95, 0.12), (0.85, 0.2), (0.6, 0.2), (0.45, 0.15), (0.3, 0.1)] {
                let r = f64::from(h).to_radians();
                colours.push(color::to_rgb([l, c * r.cos(), c * r.sin()]));
            }
        }
        colours
    }

    #[test]
    fn the_safe_accent_reads_on_every_theme() {
        let backgrounds = theme_backgrounds();
        let mut moved = 0;
        for accent in sweep() {
            for &(ref name, bg) in &backgrounds {
                let safe = contrast_safe_accent(accent, bg);
                let ratio = wcag(safe, bg);
                assert!(ratio >= AA, "{accent:?} on {name}: {safe:?} at {ratio}");
                if wcag(accent, bg) >= AA {
                    assert_eq!(safe, accent, "{accent:?} on {name} already read");
                } else {
                    moved += 1;
                    assert!(ratio < AA * 1.1, "{accent:?} on {name}: {safe:?} overshoots at {ratio}");
                    let (a, s) = (color::to_lab(accent), color::to_lab(safe));
                    if color::chroma(s) > 0.03 {
                        let d = (color::hue(a) - color::hue(s)).abs();
                        assert!(d.min(360.0 - d) < 3.0, "{accent:?} on {name}: hue moved to {safe:?}");
                    }
                }
            }
        }
        assert!(moved > 100);
    }

    #[test]
    fn random_accents_read_on_random_grounds() {
        let mut rng = Lcg(11);
        for _ in 0..300 {
            let (accent, bg) = (rng.rgb(), rng.rgb());
            let safe = contrast_safe_accent(accent, bg);
            assert!(wcag(safe, bg) >= AA, "{accent:?} on {bg:?}: {safe:?}");
        }
    }

    #[test]
    fn readable_on_picks_the_stronger_of_black_and_white() {
        assert_eq!(readable_on([0, 87, 206]), [255, 255, 255]);
        assert_eq!(readable_on([255, 241, 118]), [0, 0, 0]);
        assert_eq!(readable_on([118, 118, 118]), [0, 0, 0]);
        assert_eq!(readable_on([117, 117, 117]), [255, 255, 255]);
    }

    #[test]
    fn the_scheme_follows_the_background() {
        let accent = [0, 87, 206];
        let light = with_accent(accent, [253, 251, 255]);
        let dark = with_accent(accent, [27, 27, 30]);
        assert_eq!((light.primary, light.on_primary), (accent, [255, 255, 255]));
        assert!((tone(light.primary_container) - 90.0).abs() < 1.0);
        assert!((tone(light.on_primary_container) - 10.0).abs() < 1.0);
        assert!((tone(dark.primary_container) - 30.0).abs() < 1.0);
        assert!((tone(dark.on_primary_container) - 90.0).abs() < 1.0);
    }

    fn solid(rgba: [u8; 4], n: usize) -> Vec<[u8; 4]> {
        vec![rgba; n]
    }

    #[test]
    fn scaling_keeps_flat_colours_and_blends_edges() {
        let flat: Vec<u8> = [12u8, 200, 99, 255].repeat(70 * 110);
        let small = create_scaled_bitmap(&flat, 70, 110, SAMPLE_SIZE);
        assert_eq!(small.len(), (SAMPLE_SIZE * SAMPLE_SIZE) as usize);
        assert!(small.iter().all(|p| *p == [12, 200, 99, 255]));
        let mut ramp = Vec::new();
        for _ in 0..64 {
            for x in 0..64u8 {
                ramp.extend([x * 4, 0, 0, 255]);
            }
        }
        let small = create_scaled_bitmap(&ramp, 64, 64, SAMPLE_SIZE);
        assert_eq!([small[0][0], small[10][0], small[31][0], small[32 * 5 + 7][0]], [2, 82, 250, 58]);
        let tiny = create_scaled_bitmap(&[255, 0, 0, 255], 1, 1, SAMPLE_SIZE);
        assert!(tiny.iter().all(|p| *p == [255, 0, 0, 255]));
        assert!(create_scaled_bitmap(&[], 0, 0, SAMPLE_SIZE).is_empty());
        assert!(create_scaled_bitmap(&[1, 2, 3], 4, 4, SAMPLE_SIZE).is_empty());
    }

    #[test]
    fn dominant_color_picks_the_heaviest_hue() {
        let full = (SAMPLE_SIZE * SAMPLE_SIZE) as usize;
        assert_eq!(dominant_color(&solid([198, 40, 40, 255], full)), Some([198, 40, 40]));
        let mut two = solid([30, 136, 229, 255], 600);
        two.extend(solid([253, 216, 53, 255], full - 600));
        assert_eq!(dominant_color(&two), Some([30, 136, 229]));
        let mut shades = solid([200, 0, 0, 255], 512);
        shades.extend(solid([100, 0, 0, 255], 512));
        let got = dominant_color(&shades).unwrap_or_default();
        assert!(got[0] > 150 && got[0] < 200 && got[1] == 0, "{got:?}");
        assert_eq!(dominant_color(&(0..full).map(|i| [(i % 256) as u8; 4]).collect::<Vec<_>>()).map(|_| ()), None);
        assert_eq!(dominant_color(&solid([198, 40, 40, 150], full)), None);
        assert_eq!(dominant_color(&solid([198, 40, 40, 255], 1)), None);
        assert_eq!(dominant_color(&solid([60, 20, 20, 255], full)), None);
        assert_eq!(dominant_color(&[]), None);
    }

    #[test]
    fn hsv_matches_android() {
        assert_eq!(color_to_hsv(255, 0, 0), [0.0, 1.0, 1.0]);
        assert_eq!(color_to_hsv(0, 255, 0), [120.0, 1.0, 1.0]);
        assert_eq!(color_to_hsv(255, 0, 255), [300.0, 1.0, 1.0]);
        assert_eq!(color_to_hsv(128, 128, 128), [0.0, 0.0, 128.0 / 255.0]);
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Fixture {
        about: String,
        sample_size: u32,
        covers: Vec<Cover>,
        backgrounds: Vec<Background>,
        expected: Vec<Expected>,
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Cover {
        name: String,
        colors: Vec<(String, u32)>,
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Background {
        theme: String,
        bg: String,
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Expected {
        cover: String,
        dominant: Option<String>,
        schemes: Vec<Scheme>,
    }

    #[derive(Debug, Serialize, Deserialize, PartialEq)]
    struct Scheme {
        theme: String,
        primary: String,
        on_primary: String,
        primary_container: String,
        on_primary_container: String,
    }

    fn parse_rgba(hex: &str) -> [u8; 4] {
        let body = hex.trim_start_matches('#');
        let rgb = parse_hex(&format!("#{}", &body[..6.min(body.len())])).unwrap_or_default();
        let a = body.get(6..8).and_then(|a| u8::from_str_radix(a, 16).ok()).unwrap_or(255);
        [rgb[0], rgb[1], rgb[2], a]
    }

    fn expand(cover: &Cover) -> Vec<[u8; 4]> {
        let n = (SAMPLE_SIZE * SAMPLE_SIZE) as usize;
        let total: u32 = cover.colors.iter().map(|(_, w)| *w).sum();
        let counts: Vec<usize> =
            cover.colors.iter().map(|(_, w)| n * *w as usize / total.max(1) as usize).collect();
        let mut pixels = Vec::with_capacity(n);
        for (i, (hex, _)) in cover.colors.iter().enumerate() {
            let extra = if i == 0 { n - counts.iter().sum::<usize>() } else { 0 };
            pixels.extend(std::iter::repeat_n(parse_rgba(hex), counts[i] + extra));
        }
        pixels
    }

    fn covers() -> Vec<Cover> {
        let c = |name: &str, colors: &[(&str, u32)]| Cover {
            name: name.to_owned(),
            colors: colors.iter().map(|(h, w)| ((*h).to_owned(), *w)).collect(),
        };
        vec![
            c("red title on white", &[("#c62828", 3), ("#ffffff", 1)]),
            c("blue over yellow", &[("#1e88e5", 5), ("#fdd835", 3), ("#212121", 2)]),
            c("two shades of one hue", &[("#2e7d32", 1), ("#66bb6a", 1)]),
            c("pale yellow", &[("#fff59d", 4), ("#fafafa", 1)]),
            c("deep purple", &[("#4a148c", 2), ("#000000", 1)]),
            c("cyan", &[("#00bcd4", 1), ("#263238", 1)]),
            c("orange", &[("#ff9800", 1), ("#ffffff", 2)]),
            c("magenta", &[("#d81b60", 1)]),
            c("greys only", &[("#ffffff", 1), ("#9e9e9e", 1), ("#202020", 1)]),
            c("transparent colour", &[("#e53935aa", 1), ("#ffffff00", 1)]),
            c("a speck of colour", &[("#808080", 1000), ("#e53935", 1)]),
            c("too dark", &[("#3a0a0a", 1)]),
        ]
    }

    fn hex(rgb: [u8; 3]) -> String {
        color::to_hex(rgb)
    }

    fn build() -> Fixture {
        let backgrounds = theme_backgrounds();
        let covers = covers();
        let expected = covers
            .iter()
            .map(|cover| {
                let dominant = dominant_color(&expand(cover));
                Expected {
                    cover: cover.name.clone(),
                    dominant: dominant.map(hex),
                    schemes: dominant
                        .map(|d| {
                            backgrounds
                                .iter()
                                .map(|(theme, bg)| {
                                    let s = accent_scheme(d, *bg);
                                    Scheme {
                                        theme: theme.clone(),
                                        primary: hex(s.primary),
                                        on_primary: hex(s.on_primary),
                                        primary_container: hex(s.primary_container),
                                        on_primary_container: hex(s.on_primary_container),
                                    }
                                })
                                .collect()
                        })
                        .unwrap_or_default(),
                }
            })
            .collect();
        Fixture {
            about: "Shared by the desktop (core/cover_accent.rs) and Android (CoverAccent) tests. Each cover is \
                    32x32 pixels: its colours (#rrggbb or #rrggbbaa) in order, colour i taking floor(1024 * w_i / \
                    sum w) pixels row by row, the first colour also taking what rounding leaves. A scheme is \
                    withAccent(contrastSafeAccent(dominant, bg), bg). Regenerate: BUNKO_WRITE_FIXTURES=1 cargo \
                    test --lib cover_accent"
                .to_owned(),
            sample_size: SAMPLE_SIZE,
            covers,
            backgrounds: backgrounds.iter().map(|(theme, bg)| Background { theme: theme.clone(), bg: hex(*bg) }).collect(),
            expected,
        }
    }

    fn fixture_path() -> PathBuf {
        Path::new(env!("CARGO_MANIFEST_DIR")).join("../tools/fixtures/cover-accent.json")
    }

    #[test]
    fn the_shared_fixture_is_current() {
        let fresh = build();
        let text = serde_json::to_string_pretty(&fresh).unwrap_or_default() + "\n";
        if std::env::var_os("BUNKO_WRITE_FIXTURES").is_some() {
            assert!(std::fs::write(fixture_path(), &text).is_ok());
        }
        let current = std::fs::read_to_string(fixture_path()).unwrap_or_default();
        assert!(
            current == text,
            "tools/fixtures/cover-accent.json is stale; run BUNKO_WRITE_FIXTURES=1 cargo test --lib cover_accent"
        );
        let parsed: Fixture = serde_json::from_str(&current).unwrap_or_else(|_| build());
        assert_eq!(parsed, fresh);
    }

    #[test]
    fn the_fixture_covers_every_case() {
        let fixture = build();
        let none = fixture.expected.iter().filter(|e| e.dominant.is_none()).count();
        assert_eq!(none, 4);
        for e in &fixture.expected {
            for s in &e.schemes {
                let bg = fixture.backgrounds.iter().find(|b| b.theme == s.theme).and_then(|b| parse_hex(&b.bg));
                let primary = parse_hex(&s.primary);
                assert!(
                    matches!((primary, bg), (Some(p), Some(b)) if wcag(p, b) >= AA),
                    "{} on {}",
                    e.cover,
                    s.theme
                );
            }
        }
        let pale = fixture.expected.iter().find(|e| e.cover == "pale yellow");
        let moved = pale.map(|e| e.schemes.iter().filter(|s| Some(&s.primary) != e.dominant.as_ref()).count());
        assert!(moved.unwrap_or(0) >= 9);
    }
}
