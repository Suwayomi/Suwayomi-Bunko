#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ImageKind {
    pub mime: &'static str,
    pub ext: &'static str,
}

impl ImageKind {
    const PNG: Self = Self { mime: "image/png", ext: "png" };
    const JPEG: Self = Self { mime: "image/jpeg", ext: "jpg" };
    const GIF: Self = Self { mime: "image/gif", ext: "gif" };
    const WEBP: Self = Self { mime: "image/webp", ext: "webp" };
    const AVIF: Self = Self { mime: "image/avif", ext: "avif" };

    fn sniff(bytes: &[u8]) -> Option<Self> {
        let at = |offset: usize, magic: &[u8]| bytes.get(offset..offset + magic.len()) == Some(magic);
        if at(0, b"\x89PNG\r\n\x1a\n") {
            Some(Self::PNG)
        } else if at(0, b"\xff\xd8\xff") {
            Some(Self::JPEG)
        } else if at(0, b"GIF87a") || at(0, b"GIF89a") {
            Some(Self::GIF)
        } else if at(0, b"RIFF") && at(8, b"WEBP") {
            Some(Self::WEBP)
        } else if at(4, b"ftypavif") || at(4, b"ftypavis") {
            Some(Self::AVIF)
        } else {
            None
        }
    }

    pub fn mime_of(bytes: &[u8]) -> &'static str {
        Self::sniff(bytes).map_or("application/octet-stream", |kind| kind.mime)
    }

    pub fn ext_of(bytes: &[u8]) -> &'static str {
        Self::sniff(bytes).unwrap_or(Self::JPEG).ext
    }
}

#[cfg(test)]
mod tests {
    use super::ImageKind;

    #[test]
    fn each_format_is_told_apart_by_its_magic_bytes() {
        assert_eq!(ImageKind::sniff(b"\x89PNG\r\n\x1a\n\0\0"), Some(ImageKind::PNG));
        assert_eq!(ImageKind::sniff(b"\xff\xd8\xff\xe0"), Some(ImageKind::JPEG));
        assert_eq!(ImageKind::sniff(b"GIF89a.."), Some(ImageKind::GIF));
        assert_eq!(ImageKind::sniff(b"RIFF\0\0\0\0WEBPVP8 "), Some(ImageKind::WEBP));
        assert_eq!(ImageKind::sniff(b"\0\0\0\x1cftypavif"), Some(ImageKind::AVIF));
        assert_eq!(ImageKind::sniff(b"<svg"), None);
        assert_eq!(ImageKind::sniff(b""), None);
        assert_eq!(ImageKind::mime_of(b"<svg"), "application/octet-stream");
        assert_eq!(ImageKind::ext_of(b"<svg"), "jpg");
    }
}
