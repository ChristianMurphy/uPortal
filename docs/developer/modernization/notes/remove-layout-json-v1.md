# Handoff: the first version of layout.json is removed

Branch `refactor/remove-layout-json-v1` in uPortal and uPortal-start, from `staging/landing-29` (`581382298`
and `9c7513f92`). It has one commit in each repository, so the removal can be left out as a whole.
**The owner can still choose to keep these addresses.**

## Why

`/api/v1/dlm/layout.json` asks for the stylesheet `DLMMobileColumns`. Commit `82c78f64e` (2017-04-18, UP-4347) removed
it with the mobile theme, before uPortal 5.0. The address has answered 500 since then, and so has
`/layout.json`, which redirects to it. The replay's recording of 5.17 has the 500 for all five roles.

An upstream pull request of 2017 ([#902](https://github.com/uPortal-Project/uPortal/pull/902)) proposed the same
removal for the same error. It was closed without a merge.

A search of the code on GitHub found these clients. Code that isn't public, such as a site's own scripts, isn't covered.

| Client | Uses |
| --- | --- |
| uPortal, uPortal-start | only v4-3 |
| `uPortal-web-components`, `navigation-web-components` | v4-3 by default |
| `Jasig/uMobile-app` | `/layout.json`, with the removed mobile theme |
| `EsupPortail/ProlongationENT` | v1 in its wrapper for uPortal 4.3, `/layout.json` in the one for uPortal 4 |

## What stays

The descriptor `JsonLayout` stays in uPortal-start's data. Without it, new databases would have 4 rows in
`UP_SS_DESC` and upgraded ones 5. The copy check would differ too: `tests/db/equivalence.sh copy` puts the
5.17 rows into a new database and compares the export with 5.17's, which has the descriptor. This comes from reading the
checks. They weren't run.

`json.xsl` stays because the descriptor gives its path, and a site's profile can use it.

## Evidence

* The tests of `uPortal-api-rest` and `uPortal-webapp` pass.
* A replay of 2387 requests on a new portal (JDK 21, HSQLDB) found these two addresses only, in five roles each. With the 13 new entries
  it passes. It fails when one of the two answers 200 or 410, or loses `X-Frame-Options`.
* `tests/api/layout-json.spec.ts` checks 404 for both and 200 for v4-3, as a guest and as a student.

## Proposed LOG row

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | REST | `/api/v1/dlm/layout.json` and `/layout.json` have answered 500 since 5.0, because the stylesheet they use was removed in 2017. | **Proposed: removed** on `refactor/remove-layout-json-v1`. Both answer 404. The descriptor `JsonLayout` and `json.xsl` stay, because upgraded databases have the descriptor. The owner decides. |
