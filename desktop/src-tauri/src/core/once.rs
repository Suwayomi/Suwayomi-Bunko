use std::sync::{Mutex, PoisonError};

pub struct StartOnce<T = ()>(Mutex<Option<T>>);

impl<T> StartOnce<T> {
    pub const fn new(parts: T) -> Self {
        Self(Mutex::new(Some(parts)))
    }

    pub fn claim(&self) -> Option<T> {
        self.0.lock().unwrap_or_else(PoisonError::into_inner).take()
    }

    pub fn claimed(&self) -> bool {
        self.0.lock().unwrap_or_else(PoisonError::into_inner).is_none()
    }
}

impl Default for StartOnce {
    fn default() -> Self {
        Self::new(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_the_first_claim_gets_the_parts() {
        let once = StartOnce::new(7);
        assert!(!once.claimed());
        assert_eq!(once.claim(), Some(7));
        assert_eq!(once.claim(), None);
        assert!(once.claimed());
        let unit = StartOnce::default();
        assert!(unit.claim().is_some() && unit.claim().is_none());
    }
}
