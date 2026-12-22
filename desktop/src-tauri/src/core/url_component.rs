use percent_encoding::percent_decode_str;

pub fn decode_url_query_component(value: &str) -> String {
    percent_decode_str(&value.replace('+', " ")).decode_utf8_lossy().into_owned()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn decodes_reader_mode_names_like_a_form_decoder() {
        assert_eq!(decode_url_query_component("Long%20Strip"), "Long Strip");
        assert_eq!(decode_url_query_component("Long+Strip"), "Long Strip");
        assert_eq!(decode_url_query_component("100%"), "100%");
        assert_eq!(decode_url_query_component("%zz"), "%zz");
        assert_eq!(decode_url_query_component("%E2%86%92"), "→");
        assert_eq!(decode_url_query_component("RTL"), "RTL");
    }
}
