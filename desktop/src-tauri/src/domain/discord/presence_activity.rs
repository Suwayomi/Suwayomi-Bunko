use super::model::discord_payloads::{Activity, Assets, ReadingActivity, Timestamps};
use crate::core::locale::Text;
use crate::domain::chapter::model::chapter_list_filter::format_chapter_number;

const APP_ICON_ASSET: &str = "bunko_discord_asset";
const APP_NAME: &str = "Bunko";
const DISCORD_TEXT_CHARS: (usize, usize) = (2, 128);

#[derive(Debug, Clone, Copy)]
pub struct PresenceOptions {
    pub show_chapter: bool,
    pub show_timestamp: bool,
}

pub fn presence_activity(
    reading: Option<&ReadingActivity>,
    cover: Option<String>,
    browsing_since: i64,
    text: &Text,
    options: PresenceOptions,
) -> Activity {
    match reading {
        None => Activity {
            kind: Activity::TYPE_WATCHING,
            details: discord_text(&text.get("Browsing the library")),
            state: None,
            status_display_type: None,
            timestamps: options.show_timestamp.then_some(Timestamps { start: browsing_since }),
            assets: Assets { large_image: APP_ICON_ASSET.to_owned(), large_text: discord_text(APP_NAME) },
        },
        Some(reading) => Activity {
            kind: Activity::TYPE_WATCHING,
            details: discord_text(&reading.manga_title),
            state: options.show_chapter.then(|| discord_text(&chapter_label(reading, text))).flatten(),
            status_display_type: Some(Activity::DISPLAY_DETAILS),
            timestamps: options.show_timestamp.then_some(Timestamps { start: reading.started_at }),
            assets: Assets {
                large_image: cover.unwrap_or_else(|| APP_ICON_ASSET.to_owned()),
                large_text: discord_text(&reading.manga_title),
            },
        },
    }
}

fn discord_text(text: &str) -> Option<String> {
    let (min, max) = DISCORD_TEXT_CHARS;
    let text = text.trim();
    let count = text.chars().count();
    if count < min {
        None
    } else if count <= max {
        Some(text.to_owned())
    } else {
        let mut cut: String = text.chars().take(max - 1).collect::<String>().trim_end().to_owned();
        cut.push('…');
        Some(cut)
    }
}

fn chapter_label(reading: &ReadingActivity, text: &Text) -> String {
    match format_chapter_number(reading.chapter_number) {
        Some(number) => text.fill("Chapter {number}", &[("number", &number)]),
        None => reading.chapter_name.clone(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn english() -> Text {
        Text::english()
    }

    fn reading(number: f32) -> ReadingActivity {
        titled("Iron Petal", number)
    }

    fn titled(title: &str, number: f32) -> ReadingActivity {
        ReadingActivity { manga_id: 4, manga_title: title.into(), chapter_name: "Extra".into(), chapter_number: number, started_at: 1000 }
    }

    const ALL: PresenceOptions = PresenceOptions { show_chapter: true, show_timestamp: true };

    #[test]
    fn browsing_shows_the_app() {
        let activity = presence_activity(None, None, 5, &english(), ALL);
        assert_eq!(activity.details.as_deref(), Some("Browsing the library"));
        assert_eq!(activity.assets.large_image, APP_ICON_ASSET);
        assert_eq!(activity.timestamps, Some(Timestamps { start: 5 }));
        assert_eq!(activity.status_display_type, None);
    }

    #[test]
    fn reading_shows_the_title_and_chapter() {
        let activity = presence_activity(Some(&reading(12.0)), Some("https://c/x.jpg".into()), 5, &english(), ALL);
        assert_eq!(activity.details.as_deref(), Some("Iron Petal"));
        assert_eq!(activity.state.as_deref(), Some("Chapter 12"));
        assert_eq!(activity.assets.large_image, "https://c/x.jpg");
        assert_eq!(activity.timestamps, Some(Timestamps { start: 1000 }));
        assert_eq!(presence_activity(Some(&reading(12.5)), None, 5, &english(), ALL).state.as_deref(), Some("Chapter 12.5"));
        assert_eq!(presence_activity(Some(&reading(-1.0)), None, 5, &english(), ALL).state.as_deref(), Some("Extra"));
    }

    #[test]
    fn options_hide_chapter_and_time() {
        let none = PresenceOptions { show_chapter: false, show_timestamp: false };
        let activity = presence_activity(Some(&reading(3.0)), None, 5, &english(), none);
        assert_eq!(activity.state, None);
        assert_eq!(activity.timestamps, None);
        assert_eq!(activity.assets.large_image, APP_ICON_ASSET);
    }

    #[test]
    fn a_long_title_is_cut_inside_discords_limit() {
        let title = "a".repeat(200);
        let activity = presence_activity(Some(&titled(&title, 1.0)), None, 5, &english(), ALL);
        let details = activity.details.unwrap();
        assert_eq!(details.chars().count(), DISCORD_TEXT_CHARS.1);
        assert!(details.ends_with('…'));
        assert_eq!(activity.assets.large_text.as_deref(), Some(details.as_str()));
    }

    #[test]
    fn a_cjk_title_is_counted_in_characters() {
        let fits = "竜".repeat(128);
        assert_eq!(fits.len(), 384);
        assert_eq!(discord_text(&fits).as_deref(), Some(fits.as_str()));
        let cut = discord_text(&"竜".repeat(129)).unwrap();
        assert_eq!(cut, format!("{}…", "竜".repeat(127)));
        assert_eq!(discord_text("𠀋𠀋𠀋").as_deref(), Some("𠀋𠀋𠀋"));
    }

    #[test]
    fn a_line_under_discords_minimum_is_left_out() {
        let activity = presence_activity(Some(&titled("K", 2.0)), None, 5, &english(), ALL);
        assert_eq!(activity.details, None);
        assert_eq!(activity.assets.large_text, None);
        assert_eq!(activity.state.as_deref(), Some("Chapter 2"));
        let json = serde_json::to_value(&activity).unwrap();
        assert!(json.get("details").is_none());
        assert!(json["assets"].get("large_text").is_none());
        assert_eq!(discord_text("ok").as_deref(), Some("ok"));
        assert_eq!(discord_text(" x "), None);
        assert_eq!(discord_text(""), None);
        let mut nameless = titled("Iron Petal", -1.0);
        nameless.chapter_name = String::new();
        assert_eq!(presence_activity(Some(&nameless), None, 5, &english(), ALL).state, None);
    }

    #[test]
    fn a_cut_drops_the_space_before_the_ellipsis() {
        let text = format!("{} {}", "a".repeat(126), "b".repeat(20));
        assert_eq!(discord_text(&text).unwrap(), format!("{}…", "a".repeat(126)));
    }
}
