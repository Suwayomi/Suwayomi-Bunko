use std::sync::LazyLock;

pub type Lab = [f64; 3];
type Mat3 = [[f64; 3]; 3];

pub const AA: f64 = 4.5;
pub const AAA: f64 = 7.0;

const STEPS: u32 = f32::MANTISSA_DIGITS;
const GAMUT_TOLERANCE: f64 = f32::EPSILON as f64;

const LINEAR_TO_LMS: Mat3 = [
    [0.4122214708, 0.5363325363, 0.0514459929],
    [0.2119034982, 0.6806995451, 0.1073969566],
    [0.0883024619, 0.2817188376, 0.6299787005],
];
const LMS_TO_LAB: Mat3 = [
    [0.2104542553, 0.793617785, -0.0040720468],
    [1.9779984951, -2.428592205, 0.4505937099],
    [0.0259040371, 0.7827717662, -0.808675766],
];
const LAB_TO_LMS: Mat3 = [
    [1.0, 0.3963377774, 0.2158037573],
    [1.0, -0.1055613458, -0.0638541728],
    [1.0, -0.0894841775, -1.291485548],
];
const LMS_TO_LINEAR: Mat3 = [
    [4.0767416621, -3.3077115913, 0.2309699292],
    [-1.2684380046, 2.6097574011, -0.3413193965],
    [-0.0041960863, -0.7034186147, 1.707614701],
];
const LUMINANCE: [f64; 3] = [0.2126, 0.7152, 0.0722];

struct Affine {
    scale: f64,
    translate: f64,
}

static PATH: LazyLock<Affine> = LazyLock::new(|| {
    let ln21 = 21f64.ln();
    Affine {
        scale: 2.0 / ln21,
        translate: -(0.05f64 * 1.05).ln() / ln21,
    }
});

fn apply(m: &Mat3, v: [f64; 3]) -> [f64; 3] {
    m.map(|row| row[0] * v[0] + row[1] * v[1] + row[2] * v[2])
}

pub fn decode(v: f64) -> f64 {
    if v <= 0.04045 {
        v / 12.92
    } else {
        ((v + 0.055) / 1.055).powf(2.4)
    }
}

pub fn encode(v: f64) -> f64 {
    if v <= 0.0031308 {
        v * 12.92
    } else {
        1.055 * v.powf(1.0 / 2.4) - 0.055
    }
}

fn linear(lab: Lab) -> [f64; 3] {
    apply(&LMS_TO_LINEAR, apply(&LAB_TO_LMS, lab).map(|c| c * c * c))
}

fn from_linear(rgb: [f64; 3]) -> Lab {
    apply(&LMS_TO_LAB, apply(&LINEAR_TO_LMS, rgb).map(f64::cbrt))
}

pub fn to_lab(rgb: [u8; 3]) -> Lab {
    from_linear(rgb.map(|c| decode(f64::from(c) / 255.0)))
}

fn in_gamut(lab: Lab) -> bool {
    linear(lab).iter().all(|v| (-GAMUT_TOLERANCE..=1.0 + GAMUT_TOLERANCE).contains(v))
}

fn scale_chroma(lab: Lab, k: f64) -> Lab {
    [lab[0], lab[1] * k, lab[2] * k]
}

fn quantized(v: f64) -> f64 {
    let q = f64::from(1u32 << STEPS);
    (v * q).round() / q
}

fn least(holds: impl Fn(f64) -> bool) -> f64 {
    if holds(0.0) {
        return 0.0;
    }
    let (mut lo, mut hi) = (0.0, 1.0);
    for _ in 0..STEPS {
        let mid = f64::midpoint(lo, hi);
        if holds(mid) {
            hi = mid;
        } else {
            lo = mid;
        }
    }
    hi
}

pub fn to_rgb(lab: Lab) -> [u8; 3] {
    let clamped = [lab[0].clamp(0.0, 1.0), lab[1], lab[2]];
    let k = 1.0 - least(|t| in_gamut(scale_chroma(clamped, 1.0 - t)));
    linear(scale_chroma(clamped, k)).map(|v| (255.0 * encode(v.clamp(0.0, 1.0))).round() as u8)
}

fn rendered(lab: Lab) -> Lab {
    to_lab(to_rgb(lab))
}

pub fn parse_hex(hex: &str) -> Option<[u8; 3]> {
    let digits = hex.trim().strip_prefix('#')?;
    if !digits.is_ascii() {
        return None;
    }
    let full = match digits.len() {
        3 => digits.chars().flat_map(|c| [c, c]).collect::<String>(),
        6 => digits.to_owned(),
        _ => return None,
    };
    let channel = |i: usize| u8::from_str_radix(&full[i..i + 2], 16).ok();
    Some([channel(0)?, channel(2)?, channel(4)?])
}

pub fn to_hex(rgb: [u8; 3]) -> String {
    let [r, g, b] = rgb;
    format!("#{r:02x}{g:02x}{b:02x}")
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Primary {
    Red,
    Yellow,
    Green,
}

impl Primary {
    pub fn lab(self) -> Lab {
        to_lab(match self {
            Self::Red => [255, 0, 0],
            Self::Yellow => [255, 255, 0],
            Self::Green => [0, 255, 0],
        })
    }
}

pub fn lch(l: f64, c: f64, hue_deg: f64) -> Lab {
    let h = hue_deg.to_radians();
    [l, c * h.cos(), c * h.sin()]
}

pub fn chroma(lab: Lab) -> f64 {
    lab[1].hypot(lab[2])
}

pub fn hue(lab: Lab) -> f64 {
    lab[2].atan2(lab[1]).to_degrees().rem_euclid(360.0)
}

pub fn mix(a: Lab, b: Lab, t: f64) -> Lab {
    [0, 1, 2].map(|i| a[i] + (b[i] - a[i]) * t)
}

fn luminance(lab: Lab) -> f64 {
    luminance_of_linear(linear(lab))
}

fn luminance_of_linear(rgb: [f64; 3]) -> f64 {
    (0..3).map(|i| LUMINANCE[i] * rgb[i]).sum::<f64>().max(0.0)
}

pub fn luminance_of_encoded(rgb: [f64; 3]) -> f64 {
    luminance_of_linear(rgb.map(|v| decode(v.clamp(0.0, 1.0))))
}

pub fn ratio_of_luminances(a: f64, b: f64) -> f64 {
    (a.max(b) + 0.05) / (a.min(b) + 0.05)
}

pub fn axis(lab: Lab) -> f64 {
    PATH.scale * (luminance(lab) + 0.05).ln() + PATH.translate
}

pub fn span(ratio: f64) -> f64 {
    PATH.scale * ratio.ln()
}

pub fn contrast(a: Lab, b: Lab) -> f64 {
    21f64.powf((axis(a) - axis(b)).abs() / 2.0)
}

pub fn side(lab: Lab) -> f64 {
    if axis(lab) < 0.0 {
        -1.0
    } else {
        1.0
    }
}

fn pole(side: f64) -> Lab {
    if side < 0.0 {
        [0.0; 3]
    } else {
        [1.0, 0.0, 0.0]
    }
}

pub fn place(seed: Lab, x: f64) -> Lab {
    let y = quantized((((x - PATH.translate) / PATH.scale).exp() - 0.05).clamp(0.0, 1.0));
    let at = |k: f64| {
        let [_, a, b] = scale_chroma(seed, k);
        [least(|l| luminance([l, a, b]) >= y), a, b]
    };
    at(1.0 - least(|t| in_gamut(at(1.0 - t))))
}

fn reads_on(grounds: &[Lab], ratio: f64) -> impl Fn(Lab) -> bool {
    let xs: Vec<f64> = grounds.iter().map(|&g| axis(rendered(g))).collect();
    let need = span(ratio);
    move |lab| {
        let x = axis(rendered(lab));
        xs.iter().all(|g| (x - g).abs() >= need)
    }
}

pub fn settle(seed: Lab, grounds: &[Lab], ratio: f64, toward_pole: f64) -> Lab {
    let x0 = axis(seed);
    let reads = reads_on(grounds, ratio);
    let at = |t: f64| place(seed, x0 + (toward_pole - x0) * t);
    at(least(|t| reads(at(t))))
}

pub fn legible(seed: Lab, grounds: &[Lab], ratio: f64) -> Lab {
    if reads_on(grounds, ratio)(seed) {
        return seed;
    }
    let xs: Vec<f64> = grounds.iter().map(|&g| axis(g)).collect();
    let lo = xs.iter().copied().fold(f64::INFINITY, f64::min);
    let hi = xs.iter().copied().fold(f64::NEG_INFINITY, f64::max);
    let (x0, d) = (axis(seed), span(ratio));
    let (below, above) = (lo - d, hi + d);
    let toward_pole = match (below >= -1.0, above <= 1.0) {
        (true, true) if x0 - below <= above - x0 => -1.0,
        (true, true) => 1.0,
        (true, false) => -1.0,
        (false, true) => 1.0,
        (false, false) if lo + 1.0 >= 1.0 - hi => -1.0,
        (false, false) => 1.0,
    };
    settle(seed, grounds, ratio, toward_pole)
}

pub fn along(from: Lab, to: Lab, grounds: &[Lab], ratio: f64) -> Lab {
    let reads = reads_on(grounds, ratio);
    mix(from, to, least(|t| reads(mix(from, to, t))))
}

pub fn toward(from: Lab, to: Lab, x: f64) -> Lab {
    let rising = axis(to) >= axis(from);
    mix(from, to, least(|t| (axis(mix(from, to, t)) >= x) == rising))
}

pub fn ink(fill: Lab, tints: &[Lab]) -> Lab {
    let across = -side(fill);
    let tint = tints.iter().copied().find(|&c| side(c) == across).unwrap_or_else(|| pole(across));
    legible(tint, &[fill], AA)
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;

    pub(crate) fn wcag(a: [u8; 3], b: [u8; 3]) -> f64 {
        let lum = |c: [u8; 3]| luminance_of_encoded(c.map(|v| f64::from(v) / 255.0));
        ratio_of_luminances(lum(a), lum(b))
    }

    pub(crate) struct Lcg(pub(crate) u64);

    impl Lcg {
        pub(crate) fn next(&mut self) -> u8 {
            self.0 = self.0.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
            (self.0 >> 56) as u8
        }

        pub(crate) fn rgb(&mut self) -> [u8; 3] {
            [self.next(), self.next(), self.next()]
        }
    }

    #[test]
    fn the_path_runs_from_black_to_white_through_the_origin() {
        assert!((axis([0.0; 3]) + 1.0).abs() < 1e-9);
        assert!((axis([1.0, 0.0, 0.0]) - 1.0).abs() < 1e-6);
        assert!((contrast([0.0; 3], [1.0, 0.0, 0.0]) - 21.0).abs() < 1e-3);
        let origin = place([0.5, 0.0, 0.0], 0.0);
        assert!((contrast(origin, [0.0; 3]) - 21f64.sqrt()).abs() < 1e-3);
        assert!((contrast(origin, [1.0, 0.0, 0.0]) - 21f64.sqrt()).abs() < 1e-3);
        assert!((span(21.0) - 2.0).abs() < 1e-12);
    }

    #[test]
    fn contrast_is_the_wcag_ratio() {
        let mut rng = Lcg(7);
        for _ in 0..2000 {
            let (a, b) = (rng.rgb(), rng.rgb());
            let want = wcag(a, b);
            let got = contrast(to_lab(a), to_lab(b));
            assert!((got - want).abs() / want < 1e-6, "{a:?} {b:?}: {got} vs {want}");
        }
    }

    #[test]
    fn bytes_survive_the_round_trip() {
        for v in 0..=255u8 {
            assert_eq!(to_rgb(to_lab([v, v, v])), [v, v, v]);
        }
        for r in (0..=255u8).step_by(15) {
            for g in (0..=255u8).step_by(15) {
                for b in (0..=255u8).step_by(15) {
                    assert_eq!(to_rgb(to_lab([r, g, b])), [r, g, b]);
                }
            }
        }
        for rgb in [[230, 90, 150], [0, 87, 206], [17, 255, 3], [255, 245, 157]] {
            assert_eq!(to_rgb(to_lab(rgb)), rgb);
        }
    }

    #[test]
    fn out_of_gamut_colours_keep_lightness_and_hue_and_lose_chroma() {
        let wild = [0.7, 0.4, 0.1];
        assert!(!in_gamut(wild));
        let mapped = to_lab(to_rgb(wild));
        assert!((mapped[0] - wild[0]).abs() < 0.01);
        assert!((hue(mapped) - hue(wild)).abs() < 2.0);
        assert!(chroma(mapped) < chroma(wild));
    }

    #[test]
    fn hex_parses_and_formats() {
        assert_eq!(parse_hex("#0057ce"), Some([0, 0x57, 0xce]));
        assert_eq!(parse_hex(" #fA0 "), Some([0xff, 0xaa, 0]));
        assert_eq!(parse_hex("0057ce"), None);
        assert_eq!(parse_hex("#0057c"), None);
        assert_eq!(parse_hex("#ééé"), None);
        assert_eq!(to_hex([0, 0x57, 0xce]), "#0057ce");
    }

    #[test]
    fn legible_keeps_what_reads_and_moves_what_does_not() {
        let white = to_lab([255, 255, 255]);
        let navy = to_lab([0, 0, 128]);
        assert_eq!(legible(navy, &[white], AA), navy);
        let seed = to_lab([255, 245, 157]);
        let pale = legible(seed, &[white], AA);
        assert!(contrast(rendered(pale), white) >= AA);
        assert!((hue(pale) - hue(seed)).abs() < 1.0);
    }

    #[test]
    fn legible_changes_lightness_no_more_than_needed() {
        let white = to_lab([255, 255, 255]);
        let pale = legible(to_lab([255, 245, 157]), &[white], AA);
        let ratio = contrast(rendered(pale), white);
        assert!((AA..AA * 1.03).contains(&ratio), "{ratio}");
    }

    #[test]
    fn legible_reads_against_several_grounds() {
        let grounds = [to_lab([255, 255, 255]), to_lab([235, 235, 220])];
        let seed = to_lab([120, 200, 255]);
        let got = rendered(legible(seed, &grounds, AA));
        assert!(grounds.iter().all(|&g| contrast(got, g) >= AA));
    }
}
