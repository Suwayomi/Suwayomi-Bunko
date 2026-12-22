use crate::core::color::{self, Lab};

#[derive(Debug, Clone, PartialEq, Eq, serde::Serialize, specta::Type)]
pub struct Swatch {
    pub color: String,
    pub ink: String,
}

const PRESETS: [&str; 19] = [
    "#f44336", "#e91e63", "#ff2c93", "#9c27b0", "#673ab7", "#3f51b5", "#2196f3", "#03a9f4", "#00bcd4", "#009688",
    "#4caf50", "#8bc34a", "#cddc39", "#ffeb3b", "#ffc107", "#ff9800", "#795548", "#607d8b", "#9e9e9e",
];

const LIGHTER: [f64; 5] = [0.90, 0.72, 0.54, 0.36, 0.18];
const DARKER: [f64; 7] = [0.11, 0.22, 0.33, 0.44, 0.55, 0.66, 0.77];

const WHITE: [u8; 3] = [255, 255, 255];
const BLACK: [u8; 3] = [0, 0, 0];

fn swatch(rgb: [u8; 3]) -> Swatch {
    let fill = color::to_lab(rgb);
    let ink = if color::contrast(color::to_lab(WHITE), fill) >= color::contrast(color::to_lab(BLACK), fill) { WHITE } else { BLACK };
    Swatch { color: color::to_hex(rgb), ink: color::to_hex(ink) }
}

pub fn presets(selected: &str) -> Vec<Swatch> {
    let selected = color::parse_hex(selected);
    let rest = PRESETS.iter().filter_map(|hex| color::parse_hex(hex)).filter(|&rgb| Some(rgb) != selected);
    selected.into_iter().chain(rest).map(swatch).collect()
}

pub fn shades(seed: &str) -> Vec<Swatch> {
    let Some(rgb) = color::parse_hex(seed) else { return Vec::new() };
    let seed: Lab = color::to_lab(rgb);
    let x0 = color::axis(seed);
    let shade = |pole: f64, fraction: f64| swatch(color::to_rgb(color::place(seed, x0 + (pole - x0) * fraction)));
    LIGHTER.iter().map(|&f| shade(1.0, f)).chain(DARKER.iter().map(|&f| shade(-1.0, f))).collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn presets_lead_with_the_colour_in_use_once() {
        let all = presets("#2196F3");
        assert_eq!(all.len(), PRESETS.len());
        assert_eq!(all[0].color, "#2196f3");
        let custom = presets("#123456");
        assert_eq!(custom.len(), PRESETS.len() + 1);
        assert_eq!(custom[0].color, "#123456");
        assert_eq!(presets("").len(), PRESETS.len());
    }

    #[test]
    fn shades_run_from_light_to_dark_and_their_ink_reads() {
        let row = shades("#f44336");
        assert_eq!(row.len(), LIGHTER.len() + DARKER.len());
        let lum = |s: &Swatch| color::axis(color::to_lab(color::parse_hex(&s.color).unwrap()));
        assert!(row.windows(2).all(|w| lum(&w[0]) > lum(&w[1])));
        assert_eq!(row[0].ink, "#000000");
        assert_eq!(row.last().unwrap().ink, "#ffffff");
        assert!(shades("not a colour").is_empty());
    }
}
