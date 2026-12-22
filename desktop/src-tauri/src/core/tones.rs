use crate::core::color::{decode, encode};

const XYZ_WHITE_REFERENCE: [f64; 3] = [95.047, 100.0, 108.883];
const XYZ_EPSILON: f64 = 0.008856;
const XYZ_KAPPA: f64 = 903.3;

fn rgb_to_xyz(rgb: [u8; 3]) -> [f64; 3] {
    let [r, g, b] = rgb.map(|c| decode(f64::from(c) / 255.0));
    [
        100.0 * (r * 0.4124 + g * 0.3576 + b * 0.1805),
        100.0 * (r * 0.2126 + g * 0.7152 + b * 0.0722),
        100.0 * (r * 0.0193 + g * 0.1192 + b * 0.9505),
    ]
}

fn pivot_xyz_component_for_lab(component: f64) -> f64 {
    if component > XYZ_EPSILON {
        component.powf(1.0 / 3.0)
    } else {
        (XYZ_KAPPA * component + 16.0) / 116.0
    }
}

fn color_to_lab(rgb: [u8; 3]) -> [f64; 3] {
    let xyz = rgb_to_xyz(rgb);
    let [x, y, z] = [0, 1, 2].map(|i| pivot_xyz_component_for_lab(xyz[i] / XYZ_WHITE_REFERENCE[i]));
    [(116.0 * y - 16.0).max(0.0), 500.0 * (x - y), 200.0 * (y - z)]
}

fn java_round(v: f64) -> i64 {
    (v + 0.5).floor() as i64
}

fn xyz_to_color(xyz: [f64; 3]) -> [u8; 3] {
    let [x, y, z] = xyz;
    [
        (x * 3.2406 + y * -1.5372 + z * -0.4986) / 100.0,
        (x * -0.9689 + y * 1.8758 + z * 0.0415) / 100.0,
        (x * 0.0557 + y * -0.2040 + z * 1.0570) / 100.0,
    ]
    .map(|v| java_round(encode(v) * 255.0).clamp(0, 255) as u8)
}

fn lab_to_color(l: f64, a: f64, b: f64) -> [u8; 3] {
    let fy = (l + 16.0) / 116.0;
    let fx = a / 500.0 + fy;
    let fz = fy - b / 200.0;
    let cube = |f: f64| {
        let t = f.powi(3);
        if t > XYZ_EPSILON {
            t
        } else {
            (116.0 * f - 16.0) / XYZ_KAPPA
        }
    };
    let yr = if l > XYZ_KAPPA * XYZ_EPSILON { fy.powi(3) } else { l / XYZ_KAPPA };
    let r = [cube(fx), yr, cube(fz)];
    xyz_to_color([0, 1, 2].map(|i| r[i] * XYZ_WHITE_REFERENCE[i]))
}

pub fn tone(color: [u8; 3]) -> f64 {
    color_to_lab(color)[0]
}

pub fn at_tone(color: [u8; 3], tone: f64, max_chroma: f64) -> [u8; 3] {
    let lab = color_to_lab(color);
    let hue = lab[2].atan2(lab[1]);
    let mut chroma = lab[1].hypot(lab[2]).min(max_chroma);
    let target = tone.clamp(0.0, 100.0);
    for _ in 0..16 {
        let rgb = lab_to_color(target, chroma * hue.cos(), chroma * hue.sin());
        let back = color_to_lab(rgb);
        if (back[0] - target).abs() < 1.0 && (back[1].hypot(back[2]) - chroma).abs() < 2.5 {
            return rgb;
        }
        chroma *= 0.85;
    }
    lab_to_color(target, 0.0, 0.0)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn chroma(color: [u8; 3]) -> f64 {
        let lab = color_to_lab(color);
        lab[1].hypot(lab[2])
    }

    #[test]
    fn tones_run_from_black_to_white() {
        assert_eq!(tone([0, 0, 0]), 0.0);
        assert!((tone([255, 255, 255]) - 100.0).abs() < 0.01);
        assert!(chroma([128, 128, 128]) < 0.01);
        assert!(chroma([255, 0, 0]) > 100.0);
    }

    #[test]
    fn lab_round_trips_through_bytes() {
        for rgb in [[0, 0, 0], [255, 255, 255], [198, 40, 40], [0, 87, 206], [255, 241, 118], [3, 2, 1]] {
            let [l, a, b] = color_to_lab(rgb);
            assert_eq!(lab_to_color(l, a, b), rgb);
        }
    }

    #[test]
    fn at_tone_reaches_the_tone_and_keeps_the_hue() {
        for rgb in [[198, 40, 40], [0, 87, 206], [255, 241, 118], [46, 160, 67], [142, 36, 170]] {
            let hue = |c: [u8; 3]| {
                let lab = color_to_lab(c);
                lab[2].atan2(lab[1])
            };
            for target in [10.0, 30.0, 90.0] {
                let got = at_tone(rgb, target, f64::MAX);
                assert!((tone(got) - target).abs() < 1.0, "{rgb:?} at {target}: {got:?}");
                if chroma(got) > 5.0 {
                    let d = (hue(got) - hue(rgb)).abs();
                    assert!(d.min(std::f64::consts::TAU - d) < 0.2, "{rgb:?} at {target}: {got:?}");
                }
            }
        }
        assert_eq!(at_tone([198, 40, 40], 150.0, f64::MAX), [255, 255, 255]);
    }
}
