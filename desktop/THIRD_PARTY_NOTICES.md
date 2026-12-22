# Third-party notices

## Fonts

`src/assets/fonts/inter-*.woff2`: Inter by Rasmus Andersson (https://github.com/rsms/inter).

Licensed under the SIL Open Font License 1.1 (https://openfontlicense.org). Copyright 2016 The Inter Project
Authors. Changes: the latin and latin-ext subsets served by Google Fonts, unmodified. Full text:
`src/assets/fonts/OFL-Inter.txt`.

`src/assets/fonts/bunko-mark-*.woff2`: Noto Sans CJK JP Regular and Bold by Google and Adobe
(https://github.com/notofonts/noto-cjk).

Licensed under the SIL Open Font License 1.1 (https://openfontlicense.org). Copyright 2014-2021 Adobe
(http://www.adobe.com/), with Reserved Font Name 'Source'. Changes: subset to the single glyph 文
(U+6587) and renamed "Bunko Mark" by `tools/make_mark_font.py`. Full text: `src/assets/fonts/OFL-NotoSansCJK.txt`.

## Icons

`src/utils/icons.ts`: glyphs from Material Icons by Google (https://github.com/google/material-design-icons), taken
from the `@material-design-icons/svg` 0.14.15 package (https://github.com/marella/material-design-icons), the same
glyphs the Android app draws. Licensed under the Apache License 2.0. Changes: the SVG path data only, inlined. The
bottom navigation shapes and "mark previous as read" come from the Android app (this project). Full text:
`tools/license-texts/material-design-icons-LICENSE`.

## Suwayomi-Bunko

`src-tauri/graphql/`: the GraphQL documents and schema of Suwayomi-Bunko (https://github.com/Suwayomi/Suwayomi-Bunko),
licensed under the Mozilla Public License 2.0, like this app. Strings in `src-tauri/locales/` are taken from its
translations.

## Rust and npm dependencies

Every Rust crate and npm package the app ships (Linux and Windows) is listed with its version and license in
`src/assets/licenses.json`, written by `tools/gen_licenses.py` from `cargo metadata` and `package-lock.json`.
The full license texts each package ships (LICENSE, COPYING, NOTICE, ...) are bundled, stored once each, in
`src/assets/license-texts.json`. The few packages that publish no license file have the texts of their
repositories in `tools/license-texts/`. The app shows the list, the fonts and every text offline under
About > Open source licenses; `tools/verify.sh` fails when either file is out of date.
