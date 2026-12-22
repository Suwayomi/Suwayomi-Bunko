use crate::core::axiom::MAX_TEXTURE_SIDE;

const ENCODED_BITS_PER_PIXEL: u64 = 2;

const BUDGET: u64 = MAX_TEXTURE_SIDE * MAX_TEXTURE_SIDE * ENCODED_BITS_PER_PIXEL / u8::BITS as u64;

pub const fn budget(times: u64, per: u64) -> u64 {
    BUDGET * times / per
}

const fn budget_usize(times: u64, per: u64) -> usize {
    let bytes = budget(times, per);
    if bytes > usize::MAX as u64 {
        usize::MAX
    } else {
        bytes as usize
    }
}

pub const MAX_IMAGE_BYTES: u64 = budget(3, 1);
pub const MAX_RESPONSE_BYTES: u64 = budget(4, 1);
pub const MAX_EXTENSION_BYTES: u64 = budget(4, 1);
pub const MAX_BACKUP_BYTES: u64 = budget(16, 1);
pub const MAX_LOG_BYTES: u64 = budget(1, 8);
pub const MAX_LOCAL_MESSAGE_BYTES: usize = budget_usize(1, 256);

pub const CACHE_LIMITS_MB: [u32; 7] = [100, 200, 300, 500, 1000, 2000, 5000];
pub const MIN_CACHE_MB: u32 = CACHE_LIMITS_MB[0];
pub const MAX_CACHE_MB: u32 = CACHE_LIMITS_MB[CACHE_LIMITS_MB.len() - 1];

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct CacheLimits {
    pub images: u64,
    pub chapters: u64,
}

impl CacheLimits {
    pub const fn of(images_mb: u32, chapters_mb: u32) -> Self {
        Self { images: images_mb as u64 * 1_000_000, chapters: chapters_mb as u64 * 1_000_000 }
    }
}

pub const fn prune_target(cap: u64) -> u64 {
    cap - cap / 5
}

#[cfg(test)]
mod tests {
    use super::*;

    const MIB: u64 = 1 << 20;

    #[test]
    fn every_cap_is_a_share_of_one_budget() {
        assert_eq!(BUDGET, 16 * MIB);
        assert_eq!(
            [MAX_IMAGE_BYTES, MAX_RESPONSE_BYTES, MAX_EXTENSION_BYTES, MAX_BACKUP_BYTES],
            [48 * MIB, 64 * MIB, 64 * MIB, 256 * MIB]
        );
        assert_eq!(MAX_LOG_BYTES, 2 * MIB);
        assert_eq!(MAX_LOCAL_MESSAGE_BYTES, 64 * 1024);
        const { assert!(MAX_IMAGE_BYTES < CacheLimits::of(MIN_CACHE_MB, MIN_CACHE_MB).images) };
    }

    #[test]
    fn a_prune_leaves_a_fifth_free() {
        assert_eq!(prune_target(CacheLimits::of(100, 500).chapters), 400_000_000);
    }
}
