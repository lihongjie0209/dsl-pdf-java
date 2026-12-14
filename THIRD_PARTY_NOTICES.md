# Third-party notices

The project source has its own MIT license in `LICENSE`. That license does not
replace the licenses of bundled font fixtures, native libraries or dependencies.

## Font fixtures

- **Roboto 2.137 (2017)** — Copyright 2011 Google Inc. All Rights Reserved.
  Apache License 2.0. See `licenses/fonts-Roboto-APACHE-2.0.txt`.
- **Noto Sans Arabic 2.004** — Copyright 2015-2020 Google LLC. All Rights Reserved.
  SIL Open Font License 1.1. See `licenses/fonts-NotoSansArabic-OFL-1.1.txt`.

The original font names, copyright/license metadata and trademark notices remain
in the files. Full fixture attribution and official source/license URLs are in
[`fixtures/fonts/NOTICE.md`](fixtures/fonts/NOTICE.md). Other font fixtures, such
as the separately named limited CJK subset, retain their own attribution and
license notices beside their files.

## Reference implementation

React PDF was used for behavioral comparison and compatibility development.
Its original MIT notice is retained in `licenses/react-pdf-MIT.txt`. This
independent repository is not a GitHub fork, and the notice does not claim an
upstream association or endorsement.

## Native engines and compiler runtime components

Yoga and HarfBuzz retain their upstream notices. Native classifier packages
include a `licenses/` directory alongside their native-library manifest,
containing the upstream engine licenses, HarfBuzz source notices and its
MS-USE notice. Linux artifacts that statically link GCC runtime components also
include the GCC license and Runtime Library Exception texts. Consult
`native/source-pins.json` and `native/third-party/license-sources.json` for the
pinned provenance of those components.

Java, test and build dependencies retain their respective upstream licenses and
notices in their published artifacts. This file records project redistribution
notices; it does not relicense those dependencies under the project MIT license.
