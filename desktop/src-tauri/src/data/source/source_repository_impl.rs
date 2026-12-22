use std::sync::Arc;

use crate::core::flow::Flow;
use crate::data::scalars::long_string_scalar::{int, LongString};
use crate::data::graphql::{
    fetch_latest_manga, fetch_popular_manga, fetch_search_manga, get_source, get_source_filters, get_source_list, get_source_preferences,
    set_source_setting, FetchLatestManga, FetchPopularManga, FetchSearchManga, GetSource, GetSourceFilters, GetSourceList,
    GetSourcePreferences, SetSourceSetting,
};
use crate::data::manga::manga_repository_impl::{ToManga, ToSource};
use crate::data::util::apollo_errors::Answered;
use crate::data::util::apollo_utils::ApolloClient;
use crate::domain::source::model::manga_page::MangaPage;
use crate::domain::source::model::source::Source;
use crate::domain::source::model::source_filter::{SelectionChange, SourceFilter, TriStateValue};
use crate::domain::source::model::source_preference::{PreferenceHeader, SourcePreference};
use crate::domain::source::service::source_repository::SourceRepository;
use crate::error::AppResult;

pub struct SourceRepositoryImpl {
    apollo_client: Arc<ApolloClient>,
}

impl SourceRepositoryImpl {
    pub fn new(apollo_client: Arc<ApolloClient>) -> Self {
        Self { apollo_client }
    }
}

fn manga_page<M: ToManga>(page: Option<(Vec<M>, bool)>) -> AppResult<MangaPage> {
    let (mangas, has_next_page) = page.answered("return the page")?;
    Ok(MangaPage { manga_list: mangas.into_iter().map(|m| m.to_manga(None)).collect(), has_next_page })
}

impl SourceRepository for SourceRepositoryImpl {
    fn get_source_list(&self) -> Flow<'_, Vec<Source>> {
        Box::pin(async move {
            let data = self.apollo_client.query::<GetSourceList>(get_source_list::Variables).await?;
            Ok(data.sources.nodes.into_iter().map(|s| s.to_source()).collect())
        })
    }

    fn get_source_info(&self, source_id: &str) -> Flow<'_, Source> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let data = self.apollo_client.query::<GetSource>(get_source::Variables { id: source_id? }).await?;
            Ok(data.source.to_source())
        })
    }

    fn get_popular_manga(&self, source_id: &str, page_num: i32) -> Flow<'_, MangaPage> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let variables = fetch_popular_manga::Variables { source: source_id?, page: page_num.into() };
            let page = self.apollo_client.mutation::<FetchPopularManga>(variables).await?.fetch_source_manga;
            manga_page(page.map(|page| (page.mangas, page.has_next_page)))
        })
    }

    fn get_latest_manga(&self, source_id: &str, page_num: i32) -> Flow<'_, MangaPage> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let variables = fetch_latest_manga::Variables { source: source_id?, page: page_num.into() };
            let page = self.apollo_client.mutation::<FetchLatestManga>(variables).await?.fetch_source_manga;
            manga_page(page.map(|page| (page.mangas, page.has_next_page)))
        })
    }

    fn get_filter_list(&self, source_id: &str) -> Flow<'_, Vec<SourceFilter>> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let data = self.apollo_client.query::<GetSourceFilters>(get_source_filters::Variables { id: source_id? }).await?;
            Ok(data.source.filters.into_iter().enumerate().map(|(index, filter)| filter.to_source_filter(int(index))).collect())
        })
    }

    fn get_search_results(
        &self,
        source_id: &str,
        page_num: i32,
        search_term: Option<String>,
        filters: Option<Vec<SourceFilter>>,
    ) -> Flow<'_, MangaPage> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let variables = fetch_search_manga::Variables {
                source: source_id?,
                page: page_num.into(),
                query: search_term,
                filters: filters.map(|filters| filters.iter().filter_map(to_filter_change).flatten().collect()),
            };
            let page = self.apollo_client.mutation::<FetchSearchManga>(variables).await?.fetch_source_manga;
            manga_page(page.map(|page| (page.mangas, page.has_next_page)))
        })
    }

    fn get_source_settings(&self, source_id: &str) -> Flow<'_, Vec<SourcePreference>> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let data = self.apollo_client.query::<GetSourcePreferences>(get_source_preferences::Variables { id: source_id? }).await?;
            Ok(data.source.preferences.into_iter().enumerate().map(|(index, p)| to_source_preference(int(index), p)).collect())
        })
    }

    fn set_source_setting(&self, source_id: &str, source_preference: SourcePreference) -> Flow<'_, ()> {
        let source_id = LongString::parse(source_id);
        Box::pin(async move {
            let variables = set_source_setting::Variables { source: source_id?, change: to_preference_change(&source_preference) };
            let data = self.apollo_client.mutation::<SetSourceSetting>(variables).await?;
            data.update_source_preference.answered("change the setting")?;
            Ok(())
        })
    }
}

fn to_source_preference(position: i32, preference: get_source_preferences::GetSourcePreferencesSourcePreferences) -> SourcePreference {
    use get_source_preferences::GetSourcePreferencesSourcePreferences as On;
    match preference {
        On::CheckBoxPreference(p) => SourcePreference::CheckBox {
            header: PreferenceHeader { position, key: p.key, title: p.check_box_title, summary: p.summary, visible: p.visible, enabled: p.enabled },
            current_value: p.check_box_check_box_current_value,
            default: p.check_box_default,
        },
        On::SwitchPreference(p) => SourcePreference::Switch {
            header: PreferenceHeader { position, key: p.key, title: p.switch_preference_title, summary: p.summary, visible: p.visible, enabled: p.enabled },
            current_value: p.switch_preference_current_value,
            default: p.switch_preference_default,
        },
        On::EditTextPreference(p) => SourcePreference::EditText {
            header: PreferenceHeader { position, key: p.key, title: p.edit_text_preference_title, summary: p.summary, visible: p.visible, enabled: p.enabled },
            current_value: p.edit_text_preference_current_value,
            default: p.edit_text_preference_default,
            dialog_title: p.dialog_title,
            dialog_message: p.dialog_message,
            text: p.text,
        },
        On::ListPreference(p) => SourcePreference::List {
            header: PreferenceHeader { position, key: p.key, title: p.list_preference_title, summary: p.summary, visible: p.visible, enabled: p.enabled },
            current_value: p.list_preference_current_value,
            default: p.list_preference_default,
            entries: p.entries,
            entry_values: p.entry_values,
        },
        On::MultiSelectListPreference(p) => SourcePreference::MultiSelectList {
            header: PreferenceHeader { position, key: p.key, title: p.multi_select_list_preference_title, summary: p.summary, visible: p.visible, enabled: p.enabled },
            current_value: p.multi_select_list_preference_current_value,
            default: p.multi_select_list_preference_default,
            dialog_title: p.dialog_title,
            dialog_message: p.dialog_message,
            entries: p.entries,
            entry_values: p.entry_values,
        },
    }
}

fn to_preference_change(preference: &SourcePreference) -> set_source_setting::SourcePreferenceChangeInput {
    let mut change = set_source_setting::SourcePreferenceChangeInput {
        position: preference.position().into(),
        check_box_state: None,
        switch_state: None,
        edit_text_state: None,
        multi_select_state: None,
        list_state: None,
    };
    match preference {
        SourcePreference::CheckBox { current_value, .. } => change.check_box_state = *current_value,
        SourcePreference::Switch { current_value, .. } => change.switch_state = *current_value,
        SourcePreference::EditText { current_value, .. } => change.edit_text_state.clone_from(current_value),
        SourcePreference::MultiSelectList { current_value, .. } => change.multi_select_state.clone_from(current_value),
        SourcePreference::List { current_value, .. } => change.list_state.clone_from(current_value),
    }
    change
}

type FilterChangeInput = fetch_search_manga::FilterChangeInput;

fn change(position: i32) -> FilterChangeInput {
    FilterChangeInput {
        position: position.into(),
        check_box_state: None,
        group_change: Box::new(None),
        select_state: None,
        sort_state: None,
        text_state: None,
        tri_state: None,
    }
}

fn to_filter_change(filter: &SourceFilter) -> Option<Vec<FilterChangeInput>> {
    match filter {
        SourceFilter::Checkbox { position, default, value, .. } => (value != default)
            .then(|| vec![FilterChangeInput { check_box_state: Some(*value), ..change(*position) }]),
        SourceFilter::Header { .. } | SourceFilter::Separator { .. } => None,
        SourceFilter::Select { position, default, value, .. } => (value != default)
            .then(|| vec![FilterChangeInput { select_state: Some((*value).into()), ..change(*position) }]),
        SourceFilter::Sort { position, default, value, .. } => (value != default).then(|| {
            let sort_state = value.map(|v| fetch_search_manga::SortSelectionInput { ascending: v.ascending, index: v.index.into() });
            vec![FilterChangeInput { sort_state, ..change(*position) }]
        }),
        SourceFilter::Text { position, default, value, .. } => (value != default)
            .then(|| vec![FilterChangeInput { text_state: Some(value.clone()), ..change(*position) }]),
        SourceFilter::TriState { position, default, value, .. } => (value != default).then(|| {
            let tri_state = match value {
                TriStateValue::Ignore => fetch_search_manga::TriState::IGNORE,
                TriStateValue::Include => fetch_search_manga::TriState::INCLUDE,
                TriStateValue::Exclude => fetch_search_manga::TriState::EXCLUDE,
            };
            vec![FilterChangeInput { tri_state: Some(tri_state), ..change(*position) }]
        }),
        SourceFilter::Group { position, value, .. } => Some(
            value
                .iter()
                .filter_map(|child| {
                    let first = to_filter_change(child)?.into_iter().next()?;
                    Some(FilterChangeInput { group_change: Box::new(Some(first)), ..change(*position) })
                })
                .collect(),
        ),
    }
}

macro_rules! tri_state {
    ($module:ident, $value:expr) => {
        match $value {
            $module::TriState::INCLUDE => TriStateValue::Include,
            $module::TriState::EXCLUDE => TriStateValue::Exclude,
            _ => TriStateValue::Ignore,
        }
    };
}

macro_rules! filter_variants {
    ($ty:ty, $on:ident, $index:ident, $self:ident, $group:expr) => {
        match $self {
            $on::CheckBoxFilter(f) => SourceFilter::Checkbox { position: $index, name: f.name, default: f.check_box_filter_default, value: f.check_box_filter_default },
            $on::HeaderFilter(f) => SourceFilter::Header { position: $index, name: f.name },
            $on::SelectFilter(f) => SourceFilter::Select {
                position: $index,
                name: f.name,
                values: f.values,
                default: int(f.select_filter_default),
                value: int(f.select_filter_default),
            },
            $on::TriStateFilter(f) => {
                let default = tri_state!(get_source_filters, f.tri_state_filter_default);
                SourceFilter::TriState { position: $index, name: f.name, default, value: default }
            }
            $on::TextFilter(f) => SourceFilter::Text { position: $index, name: f.name, value: f.text_filter_default.clone(), default: f.text_filter_default },
            $on::SortFilter(f) => {
                let default = f.sort_filter_default.map(|d| SelectionChange { ascending: d.ascending, index: int(d.index) });
                SourceFilter::Sort { position: $index, name: f.name, values: f.values, default, value: default }
            }
            $on::SeparatorFilter(f) => SourceFilter::Separator { position: $index, name: f.name },
            #[allow(unreachable_patterns)]
            other => $group(other),
        }
    };
}

trait ToSourceFilter {
    fn to_source_filter(self, index: i32) -> SourceFilter;
}

impl ToSourceFilter for get_source_filters::GetSourceFiltersSourceFilters {
    fn to_source_filter(self, index: i32) -> SourceFilter {
        use get_source_filters::GetSourceFiltersSourceFilters as On;
        filter_variants!(On, On, index, self, |other: On| match other {
            On::GroupFilter(group) => SourceFilter::Group {
                position: index,
                name: group.name,
                value: group.filters.into_iter().enumerate().map(|(i, child)| child.to_source_filter(int(i))).collect(),
            },
            _ => SourceFilter::Header { position: index, name: String::new() },
        })
    }
}

impl ToSourceFilter for get_source_filters::GetSourceFiltersSourceFiltersOnGroupFilterFilters {
    fn to_source_filter(self, index: i32) -> SourceFilter {
        use get_source_filters::GetSourceFiltersSourceFiltersOnGroupFilterFilters as On;
        filter_variants!(On, On, index, self, |_other: On| SourceFilter::Header { position: index, name: String::new() })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_changed_filters_are_sent_and_groups_send_one_change_per_child() {
        let filters = [
            SourceFilter::Header { position: 0, name: "h".into() },
            SourceFilter::Checkbox { position: 1, name: "c".into(), default: false, value: false },
            SourceFilter::Select { position: 2, name: "s".into(), values: vec!["a".into(), "b".into()], default: 0, value: 1 },
            SourceFilter::Group {
                position: 3,
                name: "g".into(),
                value: vec![
                    SourceFilter::TriState { position: 0, name: "t".into(), default: TriStateValue::Ignore, value: TriStateValue::Exclude },
                    SourceFilter::Text { position: 1, name: "x".into(), default: String::new(), value: String::new() },
                    SourceFilter::Checkbox { position: 2, name: "k".into(), default: false, value: true },
                ],
            },
            SourceFilter::Sort {
                position: 4,
                name: "o".into(),
                values: vec!["n".into()],
                default: Some(SelectionChange { ascending: true, index: 0 }),
                value: Some(SelectionChange { ascending: false, index: 0 }),
            },
        ];
        let changes: Vec<FilterChangeInput> = filters.iter().filter_map(to_filter_change).flatten().collect();
        let positions: Vec<i64> = changes.iter().map(|c| c.position).collect();
        assert_eq!(positions, vec![2, 3, 3, 4]);
        assert_eq!(changes[0].select_state, Some(1));
        let group: Vec<i64> = changes[1..3].iter().map(|c| (*c.group_change).as_ref().unwrap().position).collect();
        assert_eq!(group, vec![0, 2]);
        assert!(matches!((*changes[1].group_change).as_ref().unwrap().tri_state, Some(fetch_search_manga::TriState::EXCLUDE)));
        assert!(changes[3].sort_state.as_ref().is_some_and(|s| !s.ascending));
    }
}
