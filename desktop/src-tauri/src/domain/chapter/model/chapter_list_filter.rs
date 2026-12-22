use std::cmp::Ordering;

use super::chapter::Chapter;
use super::chapter_list_options::{ChapterListOptions, ChapterSort};

pub fn apply_chapter_options<'a>(
    chapters: &'a [Chapter],
    options: &ChapterListOptions,
    is_saved_on_device: impl Fn(&Chapter) -> bool,
) -> Vec<&'a Chapter> {
    let mut visible: Vec<&Chapter> = chapters
        .iter()
        .filter(|it| {
            options.unread.matches(!it.read)
                && options.downloaded.matches(it.downloaded || is_saved_on_device(it))
                && options.bookmarked.matches(it.bookmarked)
                && !is_excluded(it, options)
        })
        .collect();
    match options.sort {
        ChapterSort::Alphabetical => {
            visible.sort_by_cached_key(|it| (it.name.to_lowercase(), it.index));
            if options.descending {
                visible.reverse();
            }
        }
        sort => visible.sort_by(|a, b| {
            let order = compare(sort, a, b);
            if options.descending {
                order.reverse()
            } else {
                order
            }
        }),
    }
    visible
}

pub fn without_excluded_scanlators<'a>(chapters: &'a [Chapter], options: &ChapterListOptions) -> Vec<&'a Chapter> {
    chapters.iter().filter(|it| !is_excluded(it, options)).collect()
}

pub fn scanlators(chapters: &[Chapter]) -> Vec<String> {
    let mut names: Vec<String> = chapters.iter().filter_map(scanlator_or_null).map(str::to_owned).collect();
    names.sort_by_key(|name| name.to_lowercase());
    names.dedup();
    names
}

pub fn missing_chapter_count<'a>(chapters: impl IntoIterator<Item = &'a Chapter>) -> i32 {
    missing_count(chapters.into_iter().map(|it| it.chapter_number))
}

fn missing_count(numbers: impl Iterator<Item = f32>) -> i32 {
    let mut whole: Vec<i32> = numbers.filter(|n| *n >= 0.0).map(|n| n as i32).collect();
    whole.sort_unstable();
    whole.dedup();
    let mut missing = 0;
    let mut previous = 0;
    for number in whole {
        if number > previous + 1 {
            missing += number - previous - 1;
        }
        previous = number;
    }
    missing
}

pub fn format_chapter_number(number: f32) -> Option<String> {
    if number < 0.0 {
        return None;
    }
    Some(if number.fract() == 0.0 { format!("{}", number as i64) } else { format!("{number}") })
}

pub fn next_readable<'a>(chapters: &'a [Chapter], current: &Chapter, options: Option<&ChapterListOptions>) -> Option<&'a Chapter> {
    readable(chapters, options).into_iter().filter(|it| it.index > current.index).min_by_key(|it| it.index)
}

pub fn previous_readable<'a>(chapters: &'a [Chapter], current: &Chapter, options: Option<&ChapterListOptions>) -> Option<&'a Chapter> {
    readable(chapters, options).into_iter().filter(|it| it.index < current.index).max_by_key(|it| it.index)
}

fn readable<'a>(chapters: &'a [Chapter], options: Option<&ChapterListOptions>) -> Vec<&'a Chapter> {
    chapters.iter().filter(|it| options.is_none_or(|options| !is_excluded(it, options))).collect()
}

fn scanlator_or_null(chapter: &Chapter) -> Option<&str> {
    chapter.scanlator.as_deref().map(str::trim).filter(|s| !s.is_empty())
}

fn is_excluded(chapter: &Chapter, options: &ChapterListOptions) -> bool {
    scanlator_or_null(chapter).is_some_and(|it| options.excluded_scanlators.contains(it))
}

fn compare(sort: ChapterSort, a: &Chapter, b: &Chapter) -> Ordering {
    let first = match sort {
        ChapterSort::Source | ChapterSort::Alphabetical => Ordering::Equal,
        ChapterSort::Number => a.chapter_number.total_cmp(&b.chapter_number),
        ChapterSort::UploadDate => a.upload_date.cmp(&b.upload_date),
    };
    first.then(a.index.cmp(&b.index))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::domain::chapter::model::chapter::ChapterMeta;
    use crate::domain::library::model::filter_state::FilterState;

    fn chapter(index: i32, number: f32, scanlator: Option<&str>, read: bool) -> Chapter {
        Chapter {
            id: i64::from(index),
            url: String::new(),
            name: format!("Chapter {number}"),
            upload_date: i64::from(100 - index),
            chapter_number: number,
            scanlator: scanlator.map(str::to_owned),
            manga_id: 1,
            read,
            bookmarked: false,
            last_page_read: 0,
            index,
            fetched_at: 0,
            real_url: None,
            page_count: None,
            last_read_at: None,
            downloaded: false,
            meta: ChapterMeta::default(),
        }
    }

    #[test]
    fn filters_sort_and_hidden_scanlators_apply_together() {
        let chapters = vec![
            chapter(1, 1.0, Some("A"), true),
            chapter(2, 2.0, Some(" B "), false),
            chapter(3, 3.0, None, false),
            chapter(4, 5.0, Some("A"), false),
        ];
        let options = ChapterListOptions {
            unread: FilterState::Included,
            excluded_scanlators: ["B".to_owned()].into(),
            ..ChapterListOptions::default()
        };
        let ids: Vec<i64> = apply_chapter_options(&chapters, &options, |_| false).iter().map(|c| c.id).collect();
        assert_eq!(ids, vec![4, 3]);
        let ascending = ChapterListOptions { sort: ChapterSort::Number, descending: false, ..ChapterListOptions::default() };
        let ids: Vec<i64> = apply_chapter_options(&chapters, &ascending, |_| false).iter().map(|c| c.id).collect();
        assert_eq!(ids, vec![1, 2, 3, 4]);
        assert_eq!(scanlators(&chapters), vec!["A", "B"]);
        assert_eq!(missing_chapter_count(&chapters), 1);
        assert_eq!(missing_chapter_count(without_excluded_scanlators(&chapters, &options)), 2);
        let downloaded = ChapterListOptions { downloaded: FilterState::Included, ..ChapterListOptions::default() };
        let ids: Vec<i64> = apply_chapter_options(&chapters, &downloaded, |c| c.id == 2).iter().map(|c| c.id).collect();
        assert_eq!(ids, vec![2]);
        assert_eq!(next_readable(&chapters, &chapters[0], Some(&options)).map(|c| c.id), Some(3));
        assert_eq!(previous_readable(&chapters, &chapters[3], None).map(|c| c.id), Some(3));
    }

    #[test]
    fn alphabetical_ignores_case_and_ties_go_by_source_order() {
        let mut chapters: Vec<Chapter> = (1..=4).map(|index| chapter(index, -1.0, None, false)).collect();
        for (chapter, name) in chapters.iter_mut().zip(["beta", "Alpha", "alpha", "Gamma"]) {
            chapter.name = name.to_owned();
        }
        let sorted = |descending| {
            let options = ChapterListOptions { sort: ChapterSort::Alphabetical, descending, ..ChapterListOptions::default() };
            apply_chapter_options(&chapters, &options, |_| false).iter().map(|c| c.id).collect::<Vec<i64>>()
        };
        assert_eq!(sorted(false), vec![2, 3, 1, 4]);
        assert_eq!(sorted(true), vec![4, 1, 3, 2]);
    }

    #[test]
    fn gaps_count_whole_numbers_only() {
        assert_eq!(missing_count([1.0, 2.0, 5.0, 5.5, -1.0].into_iter()), 2);
        assert_eq!(missing_count([3.0].into_iter()), 2);
    }

    #[test]
    fn numbers_read_as_the_server_stores_them() {
        assert_eq!(format_chapter_number(12.0).as_deref(), Some("12"));
        assert_eq!(format_chapter_number(12.5).as_deref(), Some("12.5"));
        assert_eq!(format_chapter_number(12.100_000_381_469_727_f64 as f32).as_deref(), Some("12.1"));
        assert_eq!(format_chapter_number(-1.0), None);
    }
}
