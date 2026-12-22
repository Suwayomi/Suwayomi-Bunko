use crate::core::color::{self, Lab, Primary, AA, AAA};
use crate::domain::reader::model::reader_background::ReaderBackground;

const SURFACES: [&str; 3] = ["--surface-1", "--surface-2", "--surface-3"];
const SETTLE_PASSES: usize = 4;
const HUD_ALPHA: f64 = 0.9;
pub const PURE_BLACK: [&str; 2] = ["#000000", "#0c0c0e"];

crate::core::text_enum! {
    #[derive(Default)]
    pub enum ThemePreset {
        #[default]
        Default = "default",
        Washi = "washi",
        Matcha = "matcha",
        Yozakura = "yozakura",
        Aizome = "aizome",
        Kintsugi = "kintsugi",
        Arcade = "arcade",
        Newsprint = "newsprint",
        CoralReef = "coral-reef",
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Scheme {
    Dark,
    Light,
}

impl ThemePreset {
    pub const fn base(self, scheme: Scheme) -> [&'static str; 4] {
        match (self, scheme) {
            (Self::Default, Scheme::Dark) => ["#1b1b1e", "#232327", "#aec6ff", "#e4e2e6"],
            (Self::Default, Scheme::Light) => ["#fdfbff", "#ffffff", "#0057ce", "#1b1b1e"],
            (Self::Washi, Scheme::Dark) => ["#1e1a16", "#27221d", "#e3c3a8", "#ede3d7"],
            (Self::Washi, Scheme::Light) => ["#faf5ea", "#fffcf5", "#6b4e3d", "#2b2520"],
            (Self::Matcha, Scheme::Dark) => ["#161a12", "#1e2419", "#b4d68c", "#e2e6d8"],
            (Self::Matcha, Scheme::Light) => ["#f6f8ee", "#fbfcf6", "#4a6b2a", "#1d2118"],
            (Self::Yozakura, Scheme::Dark) => ["#1c1420", "#241a29", "#ffb1d3", "#f0e1ea"],
            (Self::Yozakura, Scheme::Light) => ["#fff7fa", "#ffffff", "#a23b6e", "#2a1c23"],
            (Self::Aizome, Scheme::Dark) => ["#0f1322", "#161b2e", "#b3c3ff", "#e1e3f2"],
            (Self::Aizome, Scheme::Light) => ["#f6f7fc", "#ffffff", "#2f428f", "#191b24"],
            (Self::Kintsugi, Scheme::Dark) => ["#151413", "#1e1c1a", "#e9c46a", "#ece6da"],
            (Self::Kintsugi, Scheme::Light) => ["#faf8f3", "#fffdf8", "#7a5a0e", "#1f1c17"],
            (Self::Arcade, Scheme::Dark) => ["#120e1f", "#1a1530", "#ff6fd8", "#ece4f7"],
            (Self::Arcade, Scheme::Light) => ["#fcf7ff", "#ffffff", "#a01386", "#1f1724"],
            (Self::Newsprint, Scheme::Dark) => ["#161616", "#1f1f1f", "#ededed", "#e8e8e8"],
            (Self::Newsprint, Scheme::Light) => ["#f7f6f2", "#fdfcf9", "#1c1c1c", "#1c1c1c"],
            (Self::CoralReef, Scheme::Dark) => ["#0d1b24", "#13242f", "#ff9e87", "#e3edf2"],
            (Self::CoralReef, Scheme::Light) => ["#fff8f6", "#ffffff", "#b8432f", "#251a18"],
        }
    }

    pub const fn roles(self, scheme: Scheme) -> [&'static str; 2] {
        match (self, scheme) {
            (Self::Default, Scheme::Dark) => ["#aec6ff", "#7adc77"],
            (Self::Default, Scheme::Light) => ["#0057ce", "#006e17"],
            (Self::Washi, Scheme::Dark) => ["#d9bfa3", "#ff8a73"],
            (Self::Washi, Scheme::Light) => ["#8a6a4f", "#c0392b"],
            (Self::Matcha, Scheme::Dark) => ["#a9c48f", "#f0b3c2"],
            (Self::Matcha, Scheme::Light) => ["#5d7a45", "#8e4a5c"],
            (Self::Yozakura, Scheme::Dark) => ["#e6bfd2", "#ffc86b"],
            (Self::Yozakura, Scheme::Light) => ["#8c5a74", "#9a5b00"],
            (Self::Aizome, Scheme::Dark) => ["#bec6ea", "#f2c14e"],
            (Self::Aizome, Scheme::Light) => ["#4a5a99", "#8a5f0a"],
            (Self::Kintsugi, Scheme::Dark) => ["#cfc3a8", "#7fd1ba"],
            (Self::Kintsugi, Scheme::Light) => ["#6e6455", "#2e7d6b"],
            (Self::Arcade, Scheme::Dark) => ["#b79cff", "#4de3ff"],
            (Self::Arcade, Scheme::Light) => ["#6c3baa", "#00788f"],
            (Self::Newsprint, Scheme::Dark) => ["#bdbdbd", "#ff6b6b"],
            (Self::Newsprint, Scheme::Light) => ["#4a4a4a", "#c8102e"],
            (Self::CoralReef, Scheme::Dark) => ["#f0b9ac", "#6adbe3"],
            (Self::CoralReef, Scheme::Light) => ["#a35a4a", "#006a71"],
        }
    }

    pub fn base_on(self, scheme: Scheme, pure_black: bool) -> [&'static str; 4] {
        let [bg, surface, accent, text] = self.base(scheme);
        match scheme {
            Scheme::Dark if pure_black => [PURE_BLACK[0], PURE_BLACK[1], accent, text],
            _ => [bg, surface, accent, text],
        }
    }

    fn css_id(self, scheme: Scheme) -> String {
        match scheme {
            Scheme::Dark => self.as_str().to_owned(),
            Scheme::Light => format!("{}-light", self.as_str()),
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Palette {
    pub bg: Lab,
    pub surface: Lab,
    pub accent: Lab,
    pub text: Lab,
}

impl Palette {
    pub fn parse([bg, surface, accent, text]: [&str; 4]) -> Option<Self> {
        let lab = |hex: &str| color::parse_hex(hex).map(color::to_lab);
        Some(Self { bg: lab(bg)?, surface: lab(surface)?, accent: lab(accent)?, text: lab(text)? })
    }
}

fn status_ratio() -> f64 {
    (AA * AAA).sqrt()
}

fn toward_by(from: Lab, to: Lab, distance: f64) -> Lab {
    let x = color::axis(from);
    let sign = (color::axis(to) - x).signum();
    color::toward(from, to, x + sign * distance)
}

fn room(ground: Lab, ink: Lab, ratio: f64) -> f64 {
    ((color::axis(ink) - color::axis(ground)).abs() - color::span(ratio)).max(0.0)
}

fn container(ground: Lab, colour: Lab, ink: Lab) -> Lab {
    toward_by(ground, colour, room(ground, ink, AA) / 2.0)
}

struct Ladder {
    surfaces: [Lab; SURFACES.len()],
    step: f64,
}

fn ladder(p: &Palette) -> Ladder {
    let step = room(p.surface, p.text, AAA) / (SURFACES.len() + 1) as f64;
    let aim = color::mix(p.text, p.accent, 0.5);
    let surfaces = std::array::from_fn(|k| toward_by(p.surface, aim, step * (k + 1) as f64));
    Ladder { surfaces, step }
}

fn under(p: &Palette, l: &Ladder) -> [Lab; 4] {
    [p.bg, p.surface, l.surfaces[0], l.surfaces[1]]
}

fn settled(mut p: Palette) -> Palette {
    for _ in 0..SETTLE_PASSES {
        let grounds = under(&p, &ladder(&p));
        let text = color::legible(p.text, &grounds, AAA);
        let accent = color::legible(p.accent, &grounds, AA);
        let same = color::to_rgb(text) == color::to_rgb(p.text) && color::to_rgb(accent) == color::to_rgb(p.accent);
        p.text = text;
        p.accent = accent;
        if same {
            break;
        }
    }
    p
}

fn status(p: &Palette, grounds: &[Lab], primary: Primary) -> Lab {
    let pure = primary.lab();
    let seed = color::lch(p.bg[0], color::chroma(pure) / 2.0, color::hue(pure));
    color::settle(seed, grounds, status_ratio(), -color::side(p.bg))
}

pub fn derive(base: Palette) -> Vec<(&'static str, Lab)> {
    let p = settled(base);
    let l = ladder(&p);
    let grounds = under(&p, &l);
    let tints = [p.bg, p.text];
    let accent_container = container(p.bg, p.accent, p.text);
    let on_accent_container = color::legible(color::place(p.accent, color::axis(p.text)), &[accent_container], AA);
    let on_accent = color::ink(p.accent, &tints);
    let ok = status(&p, &grounds, Primary::Green);
    let err = status(&p, &grounds, Primary::Red);
    let warn = status(&p, &grounds, Primary::Yellow);
    let on_err = color::ink(err, &tints);
    let muted = color::along(p.bg, p.text, &grounds, AA);
    let inverse = color::place(p.text, -color::axis(p.bg));
    let on_inverse = color::ink(inverse, &tints);
    let mut out = vec![("--bg", base.bg), ("--surface", base.surface), ("--text", p.text), ("--accent", p.accent)];
    out.extend(SURFACES.into_iter().zip(l.surfaces));
    out.extend([
        ("--divider", toward_by(p.surface, p.text, l.step)),
        ("--outline", container(p.bg, p.text, p.text)),
        ("--accent-container", accent_container),
        ("--muted-color", muted),
        ("--soft-text", color::toward(muted, p.text, f64::midpoint(color::axis(muted), color::axis(p.text)))),
        ("--on-accent", on_accent),
        ("--on-accent-container", on_accent_container),
        ("--on-accent-container-muted", color::along(accent_container, on_accent_container, &[accent_container], AA)),
        ("--ok", ok),
        ("--ok-container", container(p.surface, ok, ok)),
        ("--err", err),
        ("--err-container", container(p.surface, err, err)),
        ("--warn", warn),
        ("--on-err", on_err),
        ("--on-err-muted", color::along(err, on_err, &[err], AA)),
        ("--inverse-surface", inverse),
        ("--on-inverse", on_inverse),
        ("--on-inverse-muted", color::along(inverse, on_inverse, &[inverse], AA)),
        ("--inverse-accent", color::legible(p.accent, &[inverse], AA)),
    ]);
    out
}

const SECONDARY: [&str; 4] = ["--secondary", "--on-secondary", "--secondary-container", "--on-secondary-container"];
const TERTIARY: [&str; 4] = ["--tertiary", "--on-tertiary", "--tertiary-container", "--on-tertiary-container"];

fn accent_role(p: &Palette, grounds: &[Lab], seed: Lab, names: [&'static str; 4]) -> [(&'static str, Lab); 4] {
    let colour = color::legible(seed, grounds, AA);
    let container = container(p.bg, colour, p.text);
    let on_container = color::legible(color::place(colour, color::axis(p.text)), &[container], AA);
    [(names[0], colour), (names[1], color::ink(colour, &[p.bg, p.text])), (names[2], container), (names[3], on_container)]
}

pub fn accent_roles(base: Palette, secondary: Lab, tertiary: Lab) -> Vec<(&'static str, Lab)> {
    let p = settled(base);
    let grounds = under(&p, &ladder(&p));
    let mut out = accent_role(&p, &grounds, secondary, SECONDARY).to_vec();
    out.extend(accent_role(&p, &grounds, tertiary, TERTIARY));
    out
}

#[derive(Debug, Clone, Default, PartialEq, Eq, serde::Serialize, serde::Deserialize, specta::Type)]
pub struct CustomColors {
    pub primary: String,
    pub secondary: String,
    pub tertiary: String,
}

impl CustomColors {
    pub fn is_empty(&self) -> bool {
        [&self.primary, &self.secondary, &self.tertiary].iter().all(|c| color::parse_hex(c).is_none())
    }
}

fn declarations(palette: Palette, roles: [Lab; 2]) -> Vec<(String, String)> {
    let tokens = derive(palette);
    let mut lines: Vec<(String, String)> = tokens.iter().map(|(name, lab)| ((*name).to_owned(), hex(*lab))).collect();
    if let Some((_, s2)) = tokens.iter().find(|(name, _)| *name == SURFACES[1]) {
        lines.push(("--hud-surface".to_owned(), translucent(*s2, HUD_ALPHA)));
    }
    lines.extend(accent_roles(palette, roles[0], roles[1]).into_iter().map(|(name, lab)| (name.to_owned(), hex(lab))));
    lines
}

pub fn custom_tokens(preset: ThemePreset, scheme: Scheme, pure_black: bool, colors: &CustomColors) -> Vec<(String, String)> {
    let lab = |hex: &str, fallback: &str| color::to_lab(color::parse_hex(hex).or_else(|| color::parse_hex(fallback)).unwrap_or([0, 0, 0]));
    let [bg, surface, accent, text] = preset.base_on(scheme, pure_black);
    let [secondary, tertiary] = preset.roles(scheme);
    let palette = Palette { bg: lab(bg, bg), surface: lab(surface, surface), accent: lab(&colors.primary, accent), text: lab(text, text) };
    declarations(palette, [lab(&colors.secondary, secondary), lab(&colors.tertiary, tertiary)])
}

pub fn tinted_surfaces(base: Palette, accent: Lab) -> [Lab; SURFACES.len()] {
    ladder(&Palette { accent, ..settled(base) }).surfaces
}

fn reader_ground(background: ReaderBackground) -> Option<[&'static str; 2]> {
    match background {
        ReaderBackground::Black => Some(["#000000", "#ffffff"]),
        ReaderBackground::Gray => Some(["#202125", "#ffffff"]),
        ReaderBackground::White => Some(["#ffffff", "#000000"]),
        ReaderBackground::System => None,
    }
}

pub struct Variant {
    pub name: String,
    pub selector: String,
    pub scheme: Scheme,
    pub base: [&'static str; 4],
    pub roles: [&'static str; 2],
}

pub fn variants() -> Vec<Variant> {
    let mut out = Vec::new();
    for preset in ThemePreset::ALL {
        for scheme in [Scheme::Dark, Scheme::Light] {
            let id = preset.css_id(scheme);
            let fallback = if preset == ThemePreset::default() && scheme == Scheme::Dark { ":root, " } else { "" };
            out.push(Variant {
                selector: format!("{fallback}:root[data-theme=\"{id}\"], [data-preview=\"{id}\"]"),
                name: id,
                scheme,
                base: preset.base(scheme),
                roles: preset.roles(scheme),
            });
        }
    }
    for preset in ThemePreset::ALL {
        out.push(Variant {
            name: format!("{}-black", preset.as_str()),
            selector: format!(":root[data-theme=\"{}\"][data-black]", preset.as_str()),
            scheme: Scheme::Dark,
            base: preset.base_on(Scheme::Dark, true),
            roles: preset.roles(Scheme::Dark),
        });
    }
    out
}

fn hex(lab: Lab) -> String {
    color::to_hex(color::to_rgb(lab))
}

fn translucent(lab: Lab, alpha: f64) -> String {
    format!("{}{:02x}", hex(lab), (alpha * 255.0).round() as u8)
}

fn block(selector: &str, declarations: &[(String, String)]) -> String {
    let body: Vec<String> = declarations.iter().map(|(k, v)| format!("  {k}: {v};")).collect();
    format!("{selector} {{\n{}\n}}\n", body.join("\n"))
}

pub fn css() -> String {
    let mut out = String::from(
        "/* Generated from src-tauri/src/core/theme.rs. Regenerate: BUNKO_WRITE_BINDINGS=1 cargo test --lib bindings */\n",
    );
    for v in variants() {
        let Some(palette) = Palette::parse(v.base) else {
            continue;
        };
        let Some(roles) = v.roles.iter().map(|r| color::parse_hex(r).map(color::to_lab)).collect::<Option<Vec<_>>>() else {
            continue;
        };
        let scheme = match v.scheme {
            Scheme::Dark => "dark",
            Scheme::Light => "light",
        };
        let mut lines = vec![("color-scheme".to_owned(), scheme.to_owned())];
        lines.extend(declarations(palette, [roles[0], roles[1]]));
        out.push_str(&block(&v.selector, &lines));
    }
    for background in [ReaderBackground::Black, ReaderBackground::Gray, ReaderBackground::White] {
        let Some([bg, fg]) = reader_ground(background) else {
            continue;
        };
        let (Some(b), Some(f)) = (color::parse_hex(bg), color::parse_hex(fg)) else {
            continue;
        };
        let (b, f) = (color::to_lab(b), color::to_lab(f));
        let name = serde_json::to_value(background).ok().and_then(|v| v.as_str().map(str::to_owned)).unwrap_or_default();
        out.push_str(&block(
            &format!(".reader[data-background=\"{name}\"]"),
            &[
                ("--reader-bg".to_owned(), hex(b)),
                ("--reader-fg".to_owned(), hex(f)),
                ("--reader-muted".to_owned(), hex(color::along(b, f, &[b], AA))),
            ],
        ));
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::collections::BTreeMap;

    fn tokens(p: Palette) -> BTreeMap<&'static str, Lab> {
        derive(p).into_iter().map(|(k, v)| (k, color::to_lab(color::to_rgb(v)))).collect()
    }

    #[test]
    fn every_variant_parses_and_names_are_unique() {
        let all = variants();
        let mut names: Vec<&str> = all.iter().map(|v| v.name.as_str()).collect();
        names.sort_unstable();
        names.dedup();
        assert_eq!(names.len(), all.len());
        assert_eq!(all.len(), 3 * ThemePreset::ALL.len());
        assert!(all.iter().all(|v| Palette::parse(v.base).is_some()));
        assert!(ThemePreset::ALL.iter().all(|p| ThemePreset::parse(p.as_str()) == Some(*p)));
    }

    #[test]
    fn secondary_and_tertiary_read_like_the_accent() {
        for preset in ThemePreset::ALL {
            for scheme in [Scheme::Dark, Scheme::Light] {
                for pure_black in [false, true] {
                    let custom = custom_tokens(preset, scheme, pure_black, &CustomColors::default());
                    let t: BTreeMap<&str, Lab> =
                        custom.iter().filter(|(k, _)| k != "--hud-surface").map(|(k, v)| (k.as_str(), color::to_lab(color::parse_hex(v).unwrap_or_else(|| panic!("{k}: {v}"))))).collect();
                    let reads = |ink: &str, fill: &str| {
                        let got = color::contrast(t[ink], t[fill]);
                        assert!(got >= AA - 1e-9, "{preset:?} {scheme:?} {pure_black}: {ink} on {fill} is {got}");
                    };
                    for role in ["--secondary", "--tertiary"] {
                        for fill in ["--bg", "--surface", "--surface-1", "--surface-2"] {
                            reads(role, fill);
                        }
                        reads(&format!("--on-{}", &role[2..]), role);
                        reads(&format!("--on-{}-container", &role[2..]), &format!("{role}-container"));
                    }
                }
            }
        }
    }

    #[test]
    fn custom_colours_replace_the_presets_and_stay_readable() {
        let none = custom_tokens(ThemePreset::Washi, Scheme::Dark, false, &CustomColors::default());
        let picked = CustomColors { primary: "#ff0000".into(), secondary: "#00ff00".into(), tertiary: "#0000ff".into() };
        let custom = custom_tokens(ThemePreset::Washi, Scheme::Dark, false, &picked);
        let get = |v: &[(String, String)], k: &str| v.iter().find(|(n, _)| n == k).map(|(_, c)| c.clone()).unwrap_or_default();
        for name in ["--accent", "--secondary", "--tertiary"] {
            assert_ne!(get(&none, name), get(&custom, name), "{name}");
        }
        assert_eq!(get(&none, "--bg"), get(&custom, "--bg"));
        let light = custom_tokens(ThemePreset::Washi, Scheme::Light, false, &CustomColors { primary: "#ffff00".into(), ..CustomColors::default() });
        let (accent, bg) = (get(&light, "--accent"), get(&light, "--bg"));
        let lab = |h: &str| color::to_lab(color::parse_hex(h).unwrap_or_default());
        assert!(color::contrast(lab(&accent), lab(&bg)) >= AA - 1e-9, "a pale pick is darkened on a light theme: {accent}");
        assert!(!picked.is_empty() && CustomColors::default().is_empty());
    }

    #[test]
    fn text_reads_at_aaa_on_every_surface_and_the_rest_at_aa() {
        for v in variants() {
            let t = tokens(Palette::parse(v.base).unwrap_or_else(|| panic!("{}", v.name)));
            let reads = |ink: &str, fill: &str, ratio: f64| {
                let got = color::contrast(t[ink], t[fill]);
                assert!(got >= ratio - 1e-9, "{}: {ink} on {fill} is {got}", v.name);
            };
            for fill in ["--bg", "--surface", "--surface-1", "--surface-2", "--surface-3"] {
                reads("--text", fill, AAA);
            }
            for fill in ["--bg", "--surface", "--surface-1", "--surface-2"] {
                reads("--muted-color", fill, AA);
                reads("--soft-text", fill, AA);
                reads("--accent", fill, AA);
                reads("--err", fill, AA);
                reads("--ok", fill, AA);
                reads("--warn", fill, AA);
            }
            reads("--on-accent", "--accent", AA);
            reads("--on-accent-container", "--accent-container", AA);
            reads("--on-accent-container-muted", "--accent-container", AA);
            reads("--err", "--err-container", AA);
            reads("--ok", "--ok-container", AA);
            reads("--on-err", "--err", AA);
            reads("--on-err-muted", "--err", AA);
            reads("--on-inverse", "--inverse-surface", AA);
            reads("--on-inverse-muted", "--inverse-surface", AA);
            reads("--inverse-accent", "--inverse-surface", AA);
        }
    }

    #[test]
    fn surfaces_climb_in_equal_steps_toward_the_text() {
        for v in variants() {
            let p = settled(Palette::parse(v.base).unwrap_or_else(|| panic!("{}", v.name)));
            let l = ladder(&p);
            let xs: Vec<f64> = std::iter::once(p.surface).chain(l.surfaces).map(color::axis).collect();
            for pair in xs.windows(2) {
                assert!(((pair[1] - pair[0]).abs() - l.step).abs() < 1e-6, "{}", v.name);
            }
        }
    }

    #[test]
    fn bunko_rpc_derives_the_same_tokens() {
        let palette = Palette::parse(["#1c1420", "#241a29", "#ffb1d3", "#f0e1ea"]).unwrap_or_else(|| panic!("yozakura"));
        let t: BTreeMap<&str, String> = derive(palette).into_iter().map(|(k, v)| (k, hex(v))).collect();
        for (name, want) in [
            ("--surface-1", "#332636"),
            ("--surface-2", "#403141"),
            ("--surface-3", "#4c3b4c"),
            ("--accent-container", "#533a4c"),
            ("--on-accent-container", "#ffdcea"),
            ("--on-accent", "#1c1420"),
            ("--outline", "#483f4b"),
            ("--muted-color", "#a79aa5"),
        ] {
            assert_eq!(t[name], want, "{name}");
        }
    }

    #[test]
    fn the_reader_grounds_are_every_fixed_background() {
        let css = css();
        for background in [ReaderBackground::Black, ReaderBackground::Gray, ReaderBackground::White] {
            assert!(reader_ground(background).is_some());
            let name = serde_json::to_value(background).unwrap_or_default();
            assert!(css.contains(&format!(".reader[data-background={name}]")), "{name}");
        }
        assert!(reader_ground(ReaderBackground::System).is_none());
    }

    #[test]
    fn a_cover_tints_the_surfaces_at_the_same_contrast() {
        for v in variants() {
            let base = Palette::parse(v.base).unwrap_or_else(|| panic!("{}", v.name));
            let theirs = tokens(base);
            for seed in [[198, 40, 40], [30, 136, 229], [255, 245, 157]] {
                let tinted = tinted_surfaces(base, color::to_lab(seed));
                for (k, s) in tinted.into_iter().enumerate() {
                    let s = color::to_lab(color::to_rgb(s));
                    assert!(color::contrast(theirs["--text"], s) >= AAA - 1e-9, "{} {seed:?} {k}", v.name);
                    let ours = theirs[SURFACES[k]];
                    assert!((color::axis(s) - color::axis(ours)).abs() < 0.01, "{} {seed:?} {k}", v.name);
                }
            }
        }
    }

    const TINT_SEEDS: [[u8; 3]; 3] = [[198, 40, 40], [30, 136, 229], [255, 245, 157]];

    #[derive(Debug, serde::Serialize, serde::Deserialize, PartialEq)]
    struct Fixture {
        about: String,
        variants: Vec<FixtureVariant>,
    }

    #[derive(Debug, serde::Serialize, serde::Deserialize, PartialEq)]
    struct FixtureVariant {
        id: String,
        palette: [String; 4],
        tokens: Vec<FixtureToken>,
        tinted: Vec<FixtureTint>,
    }

    #[derive(Debug, serde::Serialize, serde::Deserialize, PartialEq)]
    struct FixtureToken {
        name: String,
        hex: String,
    }

    #[derive(Debug, serde::Serialize, serde::Deserialize, PartialEq)]
    struct FixtureTint {
        accent: String,
        surfaces: Vec<String>,
    }

    fn fixture() -> Fixture {
        let variants = variants()
            .into_iter()
            .filter_map(|v| {
                let base = Palette::parse(v.base)?;
                Some(FixtureVariant {
                    id: v.name,
                    palette: v.base.map(str::to_owned),
                    tokens: derive(base).into_iter().map(|(name, lab)| FixtureToken { name: name.to_owned(), hex: hex(lab) }).collect(),
                    tinted: TINT_SEEDS
                        .into_iter()
                        .map(|seed| FixtureTint {
                            accent: color::to_hex(seed),
                            surfaces: tinted_surfaces(base, color::to_lab(seed)).into_iter().map(hex).collect(),
                        })
                        .collect(),
                })
            })
            .collect();
        Fixture {
            about: "Shared by the desktop (core/theme.rs) and Android (ThemeTokens) tests: each variant's palette \
                    (background, surface, accent, text), every token derive() gives it, and its surfaces tinted by \
                    three accents. Regenerate: BUNKO_WRITE_FIXTURES=1 cargo test --lib theme"
                .to_owned(),
            variants,
        }
    }

    fn fixture_path() -> std::path::PathBuf {
        std::path::Path::new(env!("CARGO_MANIFEST_DIR")).join("../tools/fixtures/theme-tokens.json")
    }

    #[test]
    fn the_shared_fixture_is_current() {
        let fresh = fixture();
        let text = serde_json::to_string_pretty(&fresh).unwrap_or_default() + "\n";
        if std::env::var_os("BUNKO_WRITE_FIXTURES").is_some() {
            assert!(std::fs::write(fixture_path(), &text).is_ok());
        }
        let current = std::fs::read_to_string(fixture_path()).unwrap_or_default();
        assert!(current == text, "tools/fixtures/theme-tokens.json is stale; run BUNKO_WRITE_FIXTURES=1 cargo test --lib theme");
        assert_eq!(fresh.variants.len(), variants().len());
    }

    #[test]
    fn the_hud_is_surface_two_at_kotlins_alpha() {
        assert_eq!(translucent([0.0; 3], HUD_ALPHA), "#000000e6");
    }
}
