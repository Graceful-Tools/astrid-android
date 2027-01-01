# Google Play listing (draft)

The text for the Play Console listing, in Gradle Play Publisher's layout, so a publishing step
could read it without changes. Nothing here uploads anything — the Play upload is Jon's
(docs/RELEASE.md).

- `listings/<locale>/` — title (≤ 30), short description (≤ 80), full description (≤ 4000)
- `release-notes/<locale>/default.txt` — "What's new" for the first release (≤ 500)
- `permissions.md`, `data-safety.md` — answers for Play's declaration forms

`PlayListingTest` (app unit tests) enforces the limits. Screenshots come from the smoke test
(`/data/local/tmp/astrid-*.png`, docs/RELEASE.md); the feature graphic (1024 × 500) is still to make.
English was approved on 2026-12-30. The other 11 languages are machine translations of it, using the
app's own words for its screens and themes; no native speaker has read them.

This is Astrid's listing. A partner's brand has its own in `brands/<slug>/play/`, written by
`scripts/make-brand-variant.sh` from its profile (brands/README.md, AATD-90).
