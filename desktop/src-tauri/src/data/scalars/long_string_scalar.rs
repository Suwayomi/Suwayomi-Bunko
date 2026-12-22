use std::fmt;

use serde::de::{self, Visitor};
use serde::{Deserialize, Deserializer, Serialize, Serializer};

use crate::error::{AppError, AppResult};

pub type Cursor = String;
pub type Duration = String;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
pub struct LongString(pub i64);

impl LongString {
    pub fn parse(value: &str) -> AppResult<Self> {
        value.parse().map(Self).map_err(|_| AppError::Validation(format!("'{value}' is not a whole number")))
    }
}

impl From<LongString> for i64 {
    fn from(value: LongString) -> Self {
        value.0
    }
}

impl fmt::Display for LongString {
    fn fmt(&self, f: &mut fmt::Formatter) -> fmt::Result {
        self.0.fmt(f)
    }
}

impl Serialize for LongString {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        serializer.collect_str(self)
    }
}

impl<'de> Deserialize<'de> for LongString {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        struct LongVisitor;

        impl Visitor<'_> for LongVisitor {
            type Value = LongString;

            fn expecting(&self, f: &mut fmt::Formatter) -> fmt::Result {
                f.write_str("a whole number written as a string")
            }

            fn visit_str<E: de::Error>(self, value: &str) -> Result<LongString, E> {
                value.parse().map(LongString).map_err(|_| E::invalid_value(de::Unexpected::Str(value), &self))
            }

            fn visit_i64<E: de::Error>(self, value: i64) -> Result<LongString, E> {
                Ok(LongString(value))
            }

            fn visit_u64<E: de::Error>(self, value: u64) -> Result<LongString, E> {
                i64::try_from(value).map(LongString).map_err(|_| E::invalid_value(de::Unexpected::Unsigned(value), &self))
            }
        }

        deserializer.deserialize_any(LongVisitor)
    }
}

#[derive(Debug, Clone, Copy, Default)]
pub struct Upload;

impl Serialize for Upload {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        serializer.serialize_unit()
    }
}

pub fn int<T: TryInto<i32> + PartialOrd + Default + Copy>(value: T) -> i32 {
    value.try_into().unwrap_or_else(|_| if value < T::default() { i32::MIN } else { i32::MAX })
}

#[cfg(test)]
mod tests {
    use serde_json::json;

    use super::*;

    #[test]
    fn long_strings_round_trip_and_reject_what_is_not_a_number() {
        for value in [0, -1, 1_700_000_000_000, i64::MAX, i64::MIN] {
            let wire = serde_json::to_value(LongString(value)).unwrap();
            assert_eq!(wire, json!(value.to_string()));
            assert_eq!(serde_json::from_value::<LongString>(wire).unwrap(), LongString(value));
        }
        assert_eq!(serde_json::from_value::<LongString>(json!(42)).unwrap(), LongString(42));
        assert_eq!(LongString::parse("2499283573021220255").unwrap(), LongString(2_499_283_573_021_220_255));
        assert!(LongString::parse("not a source").is_err());
        assert_eq!(serde_json::from_value::<Option<LongString>>(json!(null)).unwrap(), None);
        assert_eq!(serde_json::from_value::<Option<LongString>>(json!("0")).unwrap(), Some(LongString(0)));
        for bad in [json!(""), json!("12a"), json!(" 7"), json!(1.5), json!(u64::MAX), json!(true)] {
            assert!(serde_json::from_value::<LongString>(bad.clone()).is_err(), "{bad}");
        }
    }

    #[test]
    fn the_other_scalars_keep_their_wire_shape() {
        assert_eq!(serde_json::to_value(Upload).unwrap(), json!(null));
        let cursor: Cursor = serde_json::from_value(json!("YXJyYXk=")).unwrap();
        assert_eq!(serde_json::to_value(&cursor).unwrap(), json!("YXJyYXk="));
        let duration: Duration = serde_json::from_value(json!("PT15M")).unwrap();
        assert_eq!(serde_json::to_value(&duration).unwrap(), json!("PT15M"));
    }

    #[test]
    fn int_narrows_by_saturating_at_either_end() {
        assert_eq!(int(5), 5);
        assert_eq!(int(-5), -5);
        assert_eq!(int(i64::from(i32::MAX) + 1), i32::MAX);
        assert_eq!(int(i64::from(i32::MIN) - 1), i32::MIN);
        assert_eq!(int(usize::MAX), i32::MAX);
    }
}
