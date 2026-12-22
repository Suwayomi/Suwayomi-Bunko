use std::collections::VecDeque;
use std::fmt;
use std::io::Cursor;
use std::ops::Range;
use std::sync::LazyLock;

use image::codecs::gif::GifDecoder;
use image::codecs::jpeg::{JpegDecoder, JpegEncoder};
use image::codecs::png::{CompressionType, FilterType, PngDecoder, PngEncoder};
use image::codecs::webp::WebPDecoder;
use image::metadata::Orientation;
use image::{
    AnimationDecoder, DynamicImage, ImageBuffer, ImageDecoder, ImageEncoder, ImageFormat, ImageResult, Limits, Pixel, RgbaImage,
};

use crate::core::axiom::MAX_TEXTURE_SIDE;
use crate::core::color;

const MAX_PIXELS: u64 = MAX_TEXTURE_SIDE * MAX_TEXTURE_SIDE;
const MAX_DECODED_BYTES: u64 = 4 * MAX_PIXELS;
const MAX_SIDE: u32 = u16::MAX as u32;
const JPEG_QUALITY: u8 = 95;
const LIGHT_STEPS: usize = 4096;
const SCREEN_GAMMA: f64 = 2.2;
const GAMMA_SLACK: f64 = 0.05;

crate::core::text_enum! {
    #[derive(Hash)]
    pub enum Fit {
        Cover = "cover",
        Fill = "fill",
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct Shape {
    width: u32,
    height: u32,
    fit: Fit,
}

#[derive(Debug, Clone, Copy, PartialEq)]
struct Frame {
    x: f64,
    y: f64,
    w: f64,
    h: f64,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Encoding {
    Compact,
    Quick,
}

impl fmt::Display for Shape {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{}x{} {}", self.width, self.height, self.fit.as_str())
    }
}

impl Shape {
    pub fn parse(size: &str, fit: &str) -> Option<Self> {
        let side = |text: &str| {
            let digits = text.bytes().all(|b| b.is_ascii_digit());
            text.parse::<u32>().ok().filter(|side| digits && *side > 0)
        };
        let (width, height) = size.split_once('x')?;
        Some(Self { width: side(width)?, height: side(height)?, fit: Fit::parse(fit)? })
    }

    fn is_bitmap(self) -> bool {
        self.width.max(self.height) <= MAX_SIDE && u64::from(self.width) * u64::from(self.height) <= MAX_PIXELS
    }

    fn frame(self, (width, height): (u32, u32)) -> Frame {
        let (sw, sh, bw, bh) = (f64::from(width), f64::from(height), f64::from(self.width), f64::from(self.height));
        match self.fit {
            Fit::Cover => {
                let scale = (bw / sw).max(bh / sh);
                let (w, h) = (bw / scale, bh / scale);
                Frame { x: (sw - w) / 2.0, y: (sh - h) / 2.0, w, h }
            }
            Fit::Fill => Frame { x: 0.0, y: 0.0, w: sw, h: sh },
        }
    }
}

pub fn render(original: &[u8], shape: Shape, encoding: Encoding) -> ImageResult<Option<Vec<u8>>> {
    if !shape.is_bitmap() {
        return Ok(None);
    }
    let Some((image, icc)) = decode(original, (shape.width, shape.height))? else {
        return Ok(None);
    };
    encoding.encode(&resample(&image, shape), icc).map(Some)
}

fn limits() -> Limits {
    let mut limits = Limits::no_limits();
    limits.max_alloc = Some(MAX_DECODED_BYTES);
    limits
}

type Decoded = (DynamicImage, Option<Vec<u8>>);

fn decode(bytes: &[u8], size: (u32, u32)) -> ImageResult<Option<Decoded>> {
    let input = Cursor::new(bytes);
    match image::guess_format(bytes) {
        Ok(ImageFormat::Jpeg) => {
            let mut jpeg = JpegDecoder::new(input)?;
            let orientation = jpeg.orientation().unwrap_or(Orientation::NoTransforms);
            still(jpeg, orientation, size)
        }
        Ok(ImageFormat::Png) => {
            if has_broken_palette(bytes) {
                return Ok(None);
            }
            let png = PngDecoder::with_limits(input, limits())?;
            if has_own_gamma(bytes) || png.is_apng()? {
                return Ok(None);
            }
            still(png, Orientation::NoTransforms, size)
        }
        Ok(ImageFormat::WebP) if is_whole_webp(bytes) => {
            let webp = WebPDecoder::new(input)?;
            if webp.has_animation() {
                return Ok(None);
            }
            still(webp, Orientation::NoTransforms, size)
        }
        Ok(ImageFormat::Gif) => {
            let mut frames = GifDecoder::new(input.clone())?;
            frames.set_limits(limits())?;
            if frames.into_frames().nth(1).is_some_and(|frame| frame.is_ok()) {
                return Ok(None);
            }
            still(GifDecoder::new(input)?, Orientation::NoTransforms, size)
        }
        _ => Ok(None),
    }
}

fn has_own_gamma(png: &[u8]) -> bool {
    let gamma = png.windows(8).take_while(|bytes| !bytes.starts_with(b"IDAT")).find_map(|bytes| match bytes {
        &[b'g', b'A', b'M', b'A', a, b, c, d] => Some(f64::from(u32::from_be_bytes([a, b, c, d])) / 100_000.0),
        _ => None,
    });
    gamma.is_some_and(|gamma| (gamma * SCREEN_GAMMA - 1.0).abs() > GAMMA_SLACK)
}

fn has_broken_palette(png: &[u8]) -> bool {
    let mut chunks = png.windows(8).take_while(|bytes| !bytes.ends_with(b"IDAT"));
    chunks.any(|bytes| matches!(bytes, &[a, b, c, d, b'P', b'L', b'T', b'E'] if u32::from_be_bytes([a, b, c, d]) % 3 != 0))
}

fn is_whole_webp(bytes: &[u8]) -> bool {
    let mut end = 12;
    while let Some(&[a, b, c, d]) = bytes.get(end + 4..).and_then(|rest| rest.first_chunk()) {
        let size = u32::from_le_bytes([a, b, c, d]) as usize;
        end += 8 + size;
        if end > bytes.len() {
            return false;
        }
        end += size % 2;
    }
    true
}

fn still(mut decoder: impl ImageDecoder, orientation: Orientation, size: (u32, u32)) -> ImageResult<Option<Decoded>> {
    let (width, height) = decoder.dimensions();
    let shown = match orientation {
        Orientation::Rotate90 | Orientation::Rotate270 | Orientation::Rotate90FlipH | Orientation::Rotate270FlipH => (height, width),
        _ => (width, height),
    };
    if width == 0 || height == 0 || shown == size {
        return Ok(None);
    }
    let mut limits = limits();
    limits.reserve(decoder.total_bytes())?;
    decoder.set_limits(limits)?;
    let icc = decoder.icc_profile().unwrap_or_default();
    let mut image = DynamicImage::from_decoder(decoder)?;
    image.apply_orientation(orientation);
    Ok(Some((image, icc)))
}

impl Encoding {
    fn encode(self, image: &DynamicImage, icc: Option<Vec<u8>>) -> ImageResult<Vec<u8>> {
        let mut out = Vec::new();
        match self {
            Self::Compact if !image.color().has_alpha() => write(image, icc, JpegEncoder::new_with_quality(&mut out, JPEG_QUALITY))?,
            Self::Compact => write(image, icc, PngEncoder::new(&mut out))?,
            Self::Quick => write(image, icc, PngEncoder::new_with_quality(&mut out, CompressionType::Fast, FilterType::Up))?,
        }
        Ok(out)
    }
}

fn write(image: &DynamicImage, icc: Option<Vec<u8>>, mut encoder: impl ImageEncoder) -> ImageResult<()> {
    let space: &[u8] = if image.color().has_color() { b"RGB " } else { b"GRAY" };
    if let Some(icc) = icc.filter(|icc| icc.get(16..20) == Some(space)) {
        let _ = encoder.set_icc_profile(icc);
    }
    image.write_with_encoder(encoder)
}

fn resample(image: &DynamicImage, shape: Shape) -> DynamicImage {
    match image {
        DynamicImage::ImageLuma8(gray) => filter::<_, 1>(gray, shape).into(),
        DynamicImage::ImageRgb8(rgb) => filter::<_, 3>(rgb, shape).into(),
        DynamicImage::ImageRgba8(rgba) => {
            let out = filter::<_, 4>(rgba, shape);
            if is_opaque(&out) {
                DynamicImage::from(out).into_rgb8().into()
            } else {
                out.into()
            }
        }
        DynamicImage::ImageLuma16(_) => resample(&image.to_luma8().into(), shape),
        other if other.color().has_alpha() => resample(&other.to_rgba8().into(), shape),
        other => resample(&other.to_rgb8().into(), shape),
    }
}

fn is_opaque(image: &RgbaImage) -> bool {
    image.pixels().all(|pixel| pixel.0[3] == u8::MAX)
}

struct Axis {
    spans: Vec<(usize, Range<usize>)>,
    weights: Vec<f32>,
}

fn catmull_rom(x: f64) -> f64 {
    let x = x.abs();
    if x < 1.0 {
        (1.5 * x - 2.5) * x * x + 1.0
    } else if x < 2.0 {
        ((-0.5 * x + 2.5) * x - 4.0) * x + 2.0
    } else {
        0.0
    }
}

impl Axis {
    fn new(origin: f64, extent: f64, out: u32, source: u32) -> Self {
        let scale = extent / f64::from(out);
        let blur = scale.max(1.0);
        let last = i64::from(source) - 1;
        let mut spans = Vec::with_capacity(out as usize);
        let mut weights = Vec::new();
        for i in 0..out {
            let centre = origin + (f64::from(i) + 0.5) * scale;
            let first = ((centre - 2.0 * blur).floor() as i64).clamp(0, last);
            let end = ((centre + 2.0 * blur).ceil() as i64 - 1).clamp(first, last);
            let taps = (first..=end).map(|j| catmull_rom((j as f64 + 0.5 - centre) / blur));
            let sum: f64 = taps.clone().sum();
            let at = weights.len();
            weights.extend(taps.map(|weight| (weight / sum) as f32));
            spans.push((first as usize, at..weights.len()));
        }
        Self { spans, weights }
    }

    fn reach(&self) -> Range<usize> {
        let first = self.spans.first().map_or(0, |(start, _)| *start);
        let end = self.spans.iter().map(|(start, taps)| start + taps.len()).max().unwrap_or(first);
        first..end
    }

    fn blend<const C: usize>(&self, row: &[f32], first: usize, out: &mut [f32]) {
        for ((start, taps), light) in self.spans.iter().zip(out.as_chunks_mut::<C>().0) {
            let weights = &self.weights[taps.clone()];
            let row = &row[(start - first) * C..];
            let mut sum = [0.0f32; 4];
            if C == 1 {
                for (weight, value) in weights.iter().zip(row) {
                    sum[0] += weight * value;
                }
            } else {
                for (n, weight) in weights.iter().enumerate() {
                    if let Some(&[r, g, b, a]) = row[n * C..].first_chunk() {
                        sum = [sum[0] + weight * r, sum[1] + weight * g, sum[2] + weight * b, sum[3] + weight * a];
                    }
                }
            }
            light.copy_from_slice(&sum[..C]);
        }
    }
}

struct Transfer {
    light: [f32; 256],
    edges: [f32; 256],
    codes: [u8; LIGHT_STEPS + 1],
}

static SRGB: LazyLock<Transfer> = LazyLock::new(|| {
    let light = |code: f64| color::decode(code / 255.0) as f32;
    let edges: [f32; 256] = std::array::from_fn(|code| if code == 255 { f32::INFINITY } else { light(code as f64 + 0.5) });
    Transfer {
        light: std::array::from_fn(|code| light(code as f64)),
        edges,
        codes: std::array::from_fn(|step| edges.partition_point(|&edge| edge < step as f32 / LIGHT_STEPS as f32) as u8),
    }
});

impl Transfer {
    fn decode(&self, code: u8) -> f32 {
        self.light[usize::from(code)]
    }

    fn encode(&self, light: f32) -> u8 {
        let light = light.clamp(0.0, 1.0);
        let code = self.codes[(light * LIGHT_STEPS as f32) as usize];
        code + u8::from(self.edges[usize::from(code)] < light)
    }

    fn decode_line<const C: usize>(&self, line: &[u8], row: &mut [f32]) {
        if C == 4 {
            for (light, &[r, g, b, a]) in row.as_chunks_mut::<4>().0.iter_mut().zip(line.as_chunks::<4>().0) {
                let alpha = f32::from(a) / 255.0;
                *light = [self.decode(r) * alpha, self.decode(g) * alpha, self.decode(b) * alpha, alpha];
            }
        } else {
            for (light, &code) in row.iter_mut().zip(line) {
                *light = self.decode(code);
            }
        }
    }

    fn encode_line<const C: usize>(&self, row: &[f32], line: &mut [u8]) {
        if C == 4 {
            for (codes, &[r, g, b, a]) in line.as_chunks_mut::<4>().0.iter_mut().zip(row.as_chunks::<4>().0) {
                let alpha = a.clamp(0.0, 1.0);
                *codes = if alpha > 0.0 {
                    [self.encode(r / alpha), self.encode(g / alpha), self.encode(b / alpha), (alpha * 255.0).round() as u8]
                } else {
                    [0; 4]
                };
            }
        } else {
            for (code, &light) in line.iter_mut().zip(row) {
                *code = self.encode(light);
            }
        }
    }
}

fn filter<P: Pixel<Subpixel = u8>, const C: usize>(source: &ImageBuffer<P, Vec<u8>>, shape: Shape) -> ImageBuffer<P, Vec<u8>> {
    let srgb = &*SRGB;
    let frame = shape.frame(source.dimensions());
    let columns = Axis::new(frame.x, frame.w, shape.width, source.width());
    let rows = Axis::new(frame.y, frame.h, shape.height, source.height());
    let reach = columns.reach();
    let width = source.width() as usize;
    let line = |y: usize| &source.as_raw()[(y * width + reach.start) * C..(y * width + reach.end) * C];

    let mut window: VecDeque<Vec<f32>> = VecDeque::new();
    let mut spare: Vec<Vec<f32>> = Vec::new();
    let mut first = 0;
    let mut tall = vec![0.0f32; reach.len() * C + 4 - C];
    let mut small = vec![0.0f32; shape.width as usize * C];
    let mut out = ImageBuffer::new(shape.width, shape.height);
    for ((start, taps), codes) in rows.spans.iter().zip(out.chunks_exact_mut(small.len())) {
        while first < *start {
            spare.extend(window.pop_front());
            first += 1;
        }
        while first + window.len() < start + taps.len() {
            let mut row = spare.pop().unwrap_or_else(|| vec![0.0; reach.len() * C]);
            srgb.decode_line::<C>(line(first + window.len()), &mut row);
            window.push_back(row);
        }
        tall.fill(0.0);
        for (weight, row) in rows.weights[taps.clone()].iter().zip(&window) {
            for (total, light) in tall.iter_mut().zip(row) {
                *total += weight * light;
            }
        }
        columns.blend::<C>(&tall, reach.start, &mut small);
        srgb.encode_line::<C>(&small, codes);
    }
    out
}

#[cfg(test)]
mod tests {
    use image::codecs::gif::GifEncoder;
    use image::codecs::webp::WebPEncoder;
    use image::{Frame as Still, GrayImage, Luma, Rgb, RgbImage, Rgba};

    use super::*;

    const TURNED: [u8; 26] = [0x49, 0x49, 0x2a, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, 6, 0, 0, 0, 0, 0, 0, 0];

    fn shape(size: &str, fit: &str) -> Shape {
        Shape::parse(size, fit).unwrap()
    }

    fn scaled(image: impl Into<DynamicImage>, size: &str, fit: &str) -> DynamicImage {
        resample(&image.into(), shape(size, fit))
    }

    fn png(image: impl Into<DynamicImage>) -> Vec<u8> {
        let mut bytes = Vec::new();
        image.into().write_with_encoder(PngEncoder::new(&mut bytes)).unwrap();
        bytes
    }

    fn jpeg(image: impl Into<DynamicImage>) -> Vec<u8> {
        let mut bytes = Vec::new();
        image.into().write_with_encoder(JpegEncoder::new_with_quality(&mut bytes, 95)).unwrap();
        bytes
    }

    fn webp(image: impl Into<DynamicImage>) -> Vec<u8> {
        let mut bytes = Vec::new();
        image.into().write_with_encoder(WebPEncoder::new_lossless(&mut bytes)).unwrap();
        bytes
    }

    fn gif(frames: usize) -> Vec<u8> {
        let mut bytes = Vec::new();
        let frame = |n: usize| Still::new(RgbaImage::from_pixel(60, 90, Rgba([n as u8 * 90, 40, 200, 255])));
        GifEncoder::new(&mut bytes).encode_frames((0..frames).map(frame)).unwrap();
        bytes
    }

    fn animated_webp() -> Vec<u8> {
        let still = webp(RgbImage::from_pixel(60, 90, Rgb([10, 20, 30])));
        let chunk = |name: &[u8], body: &[u8]| [name, &(body.len() as u32).to_le_bytes(), body].concat();
        let frame = chunk(b"ANMF", &[&[0; 6][..], &[59, 0, 0, 89, 0, 0], &[40, 0, 0, 0], &still[12..]].concat());
        let header = chunk(b"VP8X", &[2, 0, 0, 0, 59, 0, 0, 89, 0, 0]);
        let body = [b"WEBP".to_vec(), header, chunk(b"ANIM", &[0; 6]), frame.clone(), frame].concat();
        chunk(b"RIFF", &body)
    }

    fn photo(width: u32, height: u32) -> RgbImage {
        RgbImage::from_fn(width, height, |x, y| Rgb([(x * 7 + y) as u8, (y * 5) as u8, ((x ^ y) * 3) as u8]))
    }

    fn made(original: &[u8], size: &str, fit: &str, encoding: Encoding) -> DynamicImage {
        image::load_from_memory(&render(original, shape(size, fit), encoding).unwrap().unwrap()).unwrap()
    }

    #[test]
    fn a_shape_is_two_sides_and_a_known_fit() {
        assert_eq!(shape("187x281", "cover"), Shape { width: 187, height: 281, fit: Fit::Cover });
        assert_eq!(shape("900x1320", "fill").to_string(), "900x1320 fill");
        let malformed = ["", "x", "187", "187x", "x281", "0x281", "187x0", "-187x281", "+187x281", "187x281x1", "187X281", "1.5x2", " 187x281"];
        for size in malformed.into_iter().chain(["4294967296x1"]) {
            assert_eq!(Shape::parse(size, "cover"), None, "{size:?}");
        }
        for fit in ["", "contain", "Cover", "cover "] {
            assert_eq!(Shape::parse("187x281", fit), None, "{fit:?}");
        }
    }

    #[test]
    fn every_srgb_code_survives_the_round_trip_through_linear_light() {
        for code in 0..=255u8 {
            assert_eq!(SRGB.encode(SRGB.decode(code)), code);
        }
        for step in 0..=1_000_000 {
            let light = step as f32 / 1_000_000.0;
            assert_eq!(usize::from(SRGB.encode(light)), SRGB.edges.partition_point(|&edge| edge < light), "{light}");
        }
        assert_eq!([SRGB.encode(-1.0), SRGB.encode(2.0), SRGB.encode(f32::NAN)], [0, 255, 0]);
    }

    #[test]
    fn fine_detail_keeps_its_brightness() {
        let stripes = GrayImage::from_fn(256, 256, |x, _| Luma([if x % 2 == 0 { 0 } else { 255 }]));
        let out = scaled(stripes, "32x32", "cover").into_luma8();
        let expected = SRGB.encode(0.5);
        assert_eq!(expected, 188);
        for (x, _, pixel) in out.enumerate_pixels() {
            let slack = if x == 0 || x == 31 { 6 } else { 1 };
            assert!(pixel.0[0].abs_diff(expected) <= slack, "column {x}: {:?} vs {expected}", pixel.0);
        }
    }

    #[test]
    fn detail_beyond_the_output_resolution_turns_into_flat_grey() {
        let n = 512u32;
        let plate = RgbImage::from_fn(n, n, |x, y| {
            let (dx, dy) = (f64::from(x) - 256.0, f64::from(y) - 256.0);
            let v = (0.5 + 0.5 * (std::f64::consts::PI * (dx * dx + dy * dy) / f64::from(n)).cos()) * 255.0;
            Rgb([v.round() as u8; 3])
        });
        let light = |code: u8| color::decode(f64::from(code) / 255.0);
        let flat = plate.pixels().map(|pixel| light(pixel.0[0])).sum::<f64>() / f64::from(n * n);
        let out = scaled(plate, "64x64", "cover").into_rgb8();
        let errors: Vec<f64> = out
            .enumerate_pixels()
            .filter(|(x, y, _)| (12.0..30.0).contains(&(f64::from(*x) - 31.5).hypot(f64::from(*y) - 31.5)))
            .map(|(_, _, pixel)| light(pixel.0[0]) - flat)
            .collect();
        let rms = (errors.iter().map(|e| e * e).sum::<f64>() / errors.len() as f64).sqrt();
        let worst = errors.iter().fold(0.0f64, |m, e| m.max(e.abs()));
        assert!(rms < 0.012 && worst < 0.05, "aliasing: rms {rms:.4}, worst {worst:.4} around the flat {flat:.4}");
    }

    #[test]
    fn hidden_colour_under_transparency_never_bleeds_into_visible_pixels() {
        let disc = RgbaImage::from_fn(300, 300, |x, y| {
            let inside = (f64::from(x) - 150.0).hypot(f64::from(y) - 150.0) < 100.0;
            Rgba(if inside { [255, 0, 0, 255] } else { [0, 255, 0, 0] })
        });
        let DynamicImage::ImageRgba8(out) = scaled(disc, "37x37", "cover") else {
            panic!("the transparency is gone");
        };
        assert!(!is_opaque(&out));
        for pixel in out.pixels().filter(|pixel| pixel.0[3] > 0) {
            assert_eq!(pixel.0[1], 0, "green leaked into {:?}", pixel.0);
        }
    }

    #[test]
    fn cover_crops_around_the_centre_and_fill_takes_the_whole_picture() {
        assert_eq!(shape("180x180", "cover").frame((600, 900)), Frame { x: 0.0, y: 150.0, w: 600.0, h: 600.0 });
        assert_eq!(shape("180x270", "cover").frame((3600, 600)), Frame { x: 1600.0, y: 0.0, w: 400.0, h: 600.0 });
        assert_eq!(shape("180x180", "fill").frame((600, 900)), Frame { x: 0.0, y: 0.0, w: 600.0, h: 900.0 });

        let bands = RgbImage::from_fn(300, 100, |x, _| Rgb(if x < 100 { [255, 0, 0] } else if x < 200 { [0, 255, 0] } else { [0, 0, 255] }));
        let cover = scaled(bands.clone(), "50x50", "cover").into_rgb8();
        assert!(cover.enumerate_pixels().all(|(x, _, pixel)| !(2..48).contains(&x) || pixel.0 == [0, 255, 0]), "only the middle band is left");
        let fill = scaled(bands, "50x50", "fill").into_rgb8();
        assert_eq!([fill[(2, 25)], fill[(25, 25)], fill[(47, 25)]], [Rgb([255, 0, 0]), Rgb([0, 255, 0]), Rgb([0, 0, 255])]);
    }

    #[test]
    fn a_picture_that_already_fits_is_reproduced_exactly() {
        let image = photo(41, 29);
        for fit in ["cover", "fill"] {
            assert_eq!(scaled(image.clone(), "41x29", fit).into_rgb8(), image);
        }
    }

    #[test]
    fn weights_cover_the_source_and_sum_to_one_for_any_frame() {
        let mut seed = 0x2545_f491_4f6c_dd1du64;
        let mut next = |m: u32| {
            seed ^= seed << 13;
            seed ^= seed >> 7;
            seed ^= seed << 17;
            1 + (seed % u64::from(m)) as u32
        };
        for _ in 0..400 {
            let source = (next(3000), next(3000));
            let (width, height) = (next(600), next(600));
            for fit in Fit::ALL {
                let frame = Shape { width, height, fit }.frame(source);
                for (origin, extent, out, n) in [(frame.x, frame.w, width, source.0), (frame.y, frame.h, height, source.1)] {
                    let axis = Axis::new(origin, extent, out, n);
                    assert_eq!(axis.spans.len(), out as usize);
                    for (start, taps) in &axis.spans {
                        assert!(!taps.is_empty() && start + taps.len() <= n as usize);
                        let sum: f32 = axis.weights[taps.clone()].iter().sum();
                        assert!((sum - 1.0).abs() < 1e-4, "{fit:?} {source:?}->{width}x{height}: {sum}");
                    }
                }
            }
        }
    }

    #[test]
    fn a_small_gray_picture_grows_without_blocks() {
        let ramp = GrayImage::from_fn(8, 12, |x, _| Luma([x as u8 * 36]));
        let out = scaled(ramp, "64x96", "cover").into_luma8();
        let row: Vec<u8> = (0..64).map(|x| out[(x, 48)].0[0]).collect();
        let longest_run = row[4..60].chunk_by(|a, b| a == b).map(<[u8]>::len).max().unwrap();
        assert!(longest_run <= 2, "{row:?}");
    }

    #[test]
    fn a_cover_and_a_page_come_out_in_the_exact_box() {
        let original = png(photo(1000, 1500));
        for (fit, encoding) in [("cover", Encoding::Compact), ("fill", Encoding::Quick)] {
            let out = made(&original, "187x281", fit, encoding);
            assert_eq!((out.width(), out.height()), (187, 281));
        }
    }

    #[test]
    fn opaque_covers_are_jpeg_and_everything_else_is_png() {
        let format = |original: &[u8], encoding| image::guess_format(&render(original, shape("20x30", "cover"), encoding).unwrap().unwrap()).unwrap();
        let opaque = png(RgbaImage::from_pixel(60, 90, Rgba([1, 2, 3, 255])));
        let clear = png(RgbaImage::from_fn(60, 90, |x, _| Rgba(if x < 30 { [255, 0, 0, 255] } else { [0, 255, 0, 0] })));
        assert_eq!(format(&opaque, Encoding::Compact), ImageFormat::Jpeg);
        assert_eq!(format(&clear, Encoding::Compact), ImageFormat::Png);
        assert_eq!(format(&opaque, Encoding::Quick), ImageFormat::Png);
        assert!(!made(&opaque, "20x30", "cover", Encoding::Quick).color().has_alpha());
        for encoding in [Encoding::Compact, Encoding::Quick] {
            let out = made(&clear, "20x30", "cover", encoding).into_rgba8();
            assert_eq!([out[(2, 15)], out[(17, 15)]], [Rgba([255, 0, 0, 255]), Rgba([0; 4])]);
        }
    }

    #[test]
    fn gray_and_sixteen_bit_pages_keep_their_kind() {
        let gray = GrayImage::from_fn(150, 220, |x, y| Luma([(x + y) as u8]));
        let deep = ImageBuffer::<Luma<u16>, _>::from_fn(150, 220, |x, y| Luma([u16::from(gray[(x, y)].0[0]) * 257]));
        let expected = scaled(gray.clone(), "90x132", "fill").into_luma8();
        for original in [png(gray.clone()), png(DynamicImage::ImageLuma16(deep))] {
            let DynamicImage::ImageLuma8(out) = made(&original, "90x132", "fill", Encoding::Quick) else {
                panic!("a gray page became a colour one");
            };
            assert_eq!(out, expected);
        }
        assert!(matches!(made(&jpeg(gray), "90x132", "fill", Encoding::Compact), DynamicImage::ImageLuma8(_)));
        let faded = ImageBuffer::<image::LumaA<u8>, _>::from_pixel(60, 90, image::LumaA([200, 128]));
        assert_eq!(made(&png(faded), "20x30", "fill", Encoding::Quick).into_rgba8()[(9, 9)], Rgba([200, 200, 200, 128]));
    }

    #[test]
    fn a_long_strip_page_is_scaled_whole() {
        let strip = png(GrayImage::from_fn(800, 20000, |_, y| Luma([(y / 100) as u8])));
        let out = made(&strip, "200x5000", "fill", Encoding::Quick).into_luma8();
        assert_eq!(out.dimensions(), (200, 5000));
        for y in [12, 2512, 4987] {
            assert_eq!(out[(100, y)].0[0], (y * 4 / 100) as u8);
        }
    }

    #[test]
    fn only_a_jpeg_is_turned_by_its_exif_orientation() {
        let halves = RgbImage::from_fn(60, 40, |x, _| Rgb(if x < 30 { [230, 0, 0] } else { [0, 0, 230] }));
        let mut sideways = Vec::new();
        let mut encoder = JpegEncoder::new_with_quality(&mut sideways, 95);
        encoder.set_exif_metadata(TURNED.to_vec()).unwrap();
        halves.write_with_encoder(encoder).unwrap();
        let out = made(&sideways, "20x30", "fill", Encoding::Quick).into_rgb8();
        let (top, bottom) = (out[(10, 3)].0, out[(10, 26)].0);
        assert!(top[0] > 180 && top[2] < 60 && bottom[2] > 180 && bottom[0] < 60, "top {top:?}, bottom {bottom:?}");
        assert!(render(&sideways, shape("40x60", "fill"), Encoding::Quick).unwrap().is_none());

        let mut plain = Vec::new();
        let mut encoder = PngEncoder::new(&mut plain);
        encoder.set_exif_metadata(TURNED.to_vec()).unwrap();
        halves.write_with_encoder(encoder).unwrap();
        let mut lossless = Vec::new();
        let mut encoder = WebPEncoder::new_lossless(&mut lossless);
        encoder.set_exif_metadata(TURNED.to_vec()).unwrap();
        halves.write_with_encoder(encoder).unwrap();
        for original in [plain, lossless] {
            let out = made(&original, "30x20", "fill", Encoding::Quick).into_rgb8();
            assert_eq!([out[(3, 10)].0, out[(26, 10)].0], [[230, 0, 0], [0, 0, 230]]);
            assert!(render(&original, shape("60x40", "fill"), Encoding::Quick).unwrap().is_none());
        }
    }

    #[test]
    fn a_colour_profile_stays_while_it_describes_the_pixels() {
        let profile = |space: &[u8]| [&[7; 16], space, &[7; 40]].concat();
        let original = |image: DynamicImage, space: &[u8]| {
            let mut bytes = Vec::new();
            let mut encoder = PngEncoder::new(&mut bytes);
            encoder.set_icc_profile(profile(space)).unwrap();
            image.write_with_encoder(encoder).unwrap();
            bytes
        };
        let kept = |bytes: &[u8], encoding| {
            let out = render(bytes, shape("20x30", "fill"), encoding).unwrap().unwrap();
            image::ImageReader::new(Cursor::new(out)).with_guessed_format().unwrap().into_decoder().unwrap().icc_profile().unwrap()
        };
        let colour = || DynamicImage::from(photo(60, 90));
        let gray = || DynamicImage::from(GrayImage::from_pixel(60, 90, Luma([90])));
        for encoding in [Encoding::Compact, Encoding::Quick] {
            assert_eq!(kept(&original(colour(), b"RGB "), encoding), Some(profile(b"RGB ")));
            assert_eq!(kept(&original(gray(), b"GRAY"), encoding), Some(profile(b"GRAY")));
            assert_eq!(kept(&original(colour(), b"CMYK"), encoding), None);
            assert_eq!(kept(&original(gray(), b"RGB "), encoding), None);
        }
    }

    #[test]
    fn a_picture_with_nothing_to_scale_answers_none() {
        let none = |original: &[u8], size: &str| render(original, shape(size, "cover"), Encoding::Compact).unwrap().is_none();
        for original in [png(photo(60, 90)), jpeg(photo(60, 90)), webp(photo(60, 90)), gif(1)] {
            assert!(none(&original, "60x90"), "it already has the size");
            assert!(!none(&original, "20x30"));
        }
        assert!(none(&gif(2), "20x30"));
        assert!(none(&animated_webp(), "20x30"));
        let still = png(photo(60, 90));
        assert!(none(&with_chunk(&still, b"acTL", &[0, 0, 0, 1, 0, 0, 0, 0]), "20x30"));
        for (gamma, unlike_the_screen) in [(45_455u32, false), (55_556, true), (100_000, true)] {
            assert_eq!(none(&with_chunk(&still, b"gAMA", &gamma.to_be_bytes()), "20x30"), unlike_the_screen, "{gamma}");
        }
        for unknown in [&b""[..], b"<svg xmlns='http://www.w3.org/2000/svg'/>", b"\0\0\0\x1cftypavif\0\0\0\0avifmif1", b"\xff\x0a\xfa\x1f"] {
            assert!(none(unknown, "20x30"));
        }
        assert!(none(&still, "65536x1"));
        assert!(none(&still, "8193x8192"));
    }

    fn with_chunk(png: &[u8], name: &[u8], body: &[u8]) -> Vec<u8> {
        let chunk = [name, body].concat();
        [&png[..33], &(body.len() as u32).to_be_bytes(), &chunk, &crc(&chunk).to_be_bytes(), &png[33..]].concat()
    }

    fn crc(bytes: &[u8]) -> u32 {
        !bytes.iter().fold(u32::MAX, |crc, byte| (0..8).fold(crc ^ u32::from(*byte), |c, _| (c >> 1) ^ (0xedb8_8320 & (c & 1).wrapping_neg())))
    }

    #[test]
    fn a_broken_or_oversized_picture_fails_cleanly() {
        let fails = |original: &[u8]| render(original, shape("20x30", "cover"), Encoding::Compact).is_err();
        let small = png(photo(60, 90));
        let mut huge = small.clone();
        huge[16..24].copy_from_slice(&[0, 0, 0x27, 0x10, 0, 0, 0x27, 0x10]);
        let sum = crc(&huge[12..29]);
        huge[29..33].copy_from_slice(&sum.to_be_bytes());
        assert!(fails(&huge));
        let mut vast = jpeg(photo(60, 90));
        let frame = vast.windows(2).position(|marker| marker == [0xff, 0xc0]).unwrap();
        vast[frame + 5..frame + 9].copy_from_slice(&[0x27, 0x10, 0x27, 0x10]);
        assert!(fails(&vast));
        assert!(fails(&small[..small.len() / 2]));
        assert!(fails(b"\xff\xd8\xff"));
        let mut flat = gif(1);
        flat[6..10].fill(0);
        assert!(render(&flat, shape("20x30", "cover"), Encoding::Compact).unwrap().is_none());

        let mut paletted = png(DynamicImage::from(photo(60, 90)).into_luma8());
        paletted[25] = 3;
        let sum = crc(&paletted[12..29]);
        paletted[29..33].copy_from_slice(&sum.to_be_bytes());
        let mut palette = b"PLTE\x01\x02\x03\x04".to_vec();
        palette.extend(crc(&palette).to_be_bytes());
        palette.splice(0..0, 4_u32.to_be_bytes());
        paletted.splice(33..33, palette);
        assert!(render(&paletted, shape("20x30", "cover"), Encoding::Compact).unwrap().is_none());

        let mut declared = webp(photo(60, 90));
        declared[16..20].copy_from_slice(&u32::MAX.to_le_bytes());
        assert!(!is_whole_webp(&declared));
        assert!(render(&declared, shape("20x30", "cover"), Encoding::Compact).unwrap().is_none());
    }

    #[test]
    fn no_flipped_byte_takes_the_app_down() {
        let mut rng = crate::core::color::tests::Lcg(3);
        let mut below = |n: usize| (0..4).fold(0, |v, _| v << 8 | usize::from(rng.next())) % n;
        for original in [png(photo(24, 36)), jpeg(photo(24, 36)), webp(photo(24, 36)), gif(1), gif(2), animated_webp()] {
            for _ in 0..200 {
                let mut bytes = original.clone();
                for _ in 0..=below(3) {
                    let at = below(bytes.len());
                    bytes[at] = below(256) as u8;
                }
                bytes.truncate(bytes.len() - below(8));
                let _ = render(&bytes, shape("10x15", "cover"), Encoding::Quick);
            }
        }
    }
}
