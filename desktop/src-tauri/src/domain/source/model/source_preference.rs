use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
pub struct PreferenceHeader {
    pub position: i32,
    pub key: Option<String>,
    pub title: Option<String>,
    pub summary: Option<String>,
    pub visible: bool,
    pub enabled: bool,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, specta::Type)]
#[serde(tag = "type")]
pub enum SourcePreference {
    Switch {
        #[serde(flatten)]
        header: PreferenceHeader,
        current_value: Option<bool>,
        default: bool,
    },
    CheckBox {
        #[serde(flatten)]
        header: PreferenceHeader,
        current_value: Option<bool>,
        default: bool,
    },
    EditText {
        #[serde(flatten)]
        header: PreferenceHeader,
        current_value: Option<String>,
        default: Option<String>,
        dialog_title: Option<String>,
        dialog_message: Option<String>,
        text: Option<String>,
    },
    List {
        #[serde(flatten)]
        header: PreferenceHeader,
        current_value: Option<String>,
        default: Option<String>,
        entries: Vec<String>,
        entry_values: Vec<String>,
    },
    MultiSelectList {
        #[serde(flatten)]
        header: PreferenceHeader,
        current_value: Option<Vec<String>>,
        default: Option<Vec<String>>,
        dialog_title: Option<String>,
        dialog_message: Option<String>,
        entries: Vec<String>,
        entry_values: Vec<String>,
    },
}

impl SourcePreference {
    pub fn header(&self) -> &PreferenceHeader {
        match self {
            Self::Switch { header, .. }
            | Self::CheckBox { header, .. }
            | Self::EditText { header, .. }
            | Self::List { header, .. }
            | Self::MultiSelectList { header, .. } => header,
        }
    }

    pub fn position(&self) -> i32 {
        self.header().position
    }
}

#[cfg(test)]
mod tests {
    use serde_json::json;

    use super::*;

    #[test]
    fn the_header_stays_flat_on_the_wire() {
        let wire = json!({
            "type": "List", "position": 2, "key": "k", "title": "T", "summary": null, "visible": true, "enabled": false,
            "current_value": "b", "default": "a", "entries": ["A", "B"], "entry_values": ["a", "b"],
        });
        let preference: SourcePreference = serde_json::from_value(wire.clone()).unwrap();
        assert_eq!(preference.position(), 2);
        assert!(!preference.header().enabled);
        assert_eq!(serde_json::to_value(&preference).unwrap(), wire);
    }
}
