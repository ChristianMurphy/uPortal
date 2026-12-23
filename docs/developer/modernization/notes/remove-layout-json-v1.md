# Handoff: the first version of layout.json is removed

Branch `refactor/remove-layout-json-v1` in uPortal and uPortal-start, from `staging/landing-29` (`581382298`
and `9c7513f92`). It has two commits in each repository, the removal and a correction of its texts. Leave out all four to keep the addresses.
**The owner decides, see "The choice".**

## Why

`/api/v1/dlm/layout.json` asks for the stylesheet `DLMMobileColumns`. Commit `82c78f64e` (2017-04-18, UP-4347) removed
it with the mobile theme, before uPortal 5.0. With uPortal's default data, the address has answered 500
since then, and so has `/layout.json`, which redirects to it. The replay's recording of 5.17 has the
500 for all five roles.

**A site can have a working address.** Both answer 200 with valid JSON when the database has a descriptor of that name
whose stylesheet exists. The review found this. It was tried on `staging/landing-29`, before the removal:

| Descriptor `DLMMobileColumns` | Answer |
| --- | --- |
| none, as in the default data | 500 |
| the one of 4.x, with its `mobile-column.xsl` | 200, with each tab's portlets |
| one that points at `columns.xsl` | 200, with the tabs and no portlets |

A database upgraded from 4.x can still have the descriptor. The stylesheet has to come from the site, because uPortal
no longer contains it. How many sites have both isn't known. Such a site loses a working address. Its callers
have to move to v4-3, whose JSON is different (see UPGRADING-6.0).

An upstream pull request of 2017 ([#902](https://github.com/uPortal-Project/uPortal/pull/902)) proposed the same
removal for the same error. It was closed without a merge.

## The choice

* **Remove both**, as this branch does. It is simple, and a site with its own descriptor has to change its callers.
* **Keep both.** Leave the two commits of each repository out. With the default data, they go on answering 500.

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
| MOD-I? | REST | `/api/v1/dlm/layout.json` and `/layout.json` have answered 500 since 5.0 with the default data, because the descriptor `DLMMobileColumns` was removed in 2017. A site that has its own descriptor of that name gets answers. | **Proposed: removed** on `refactor/remove-layout-json-v1`. Both answer 404, and a site with its own descriptor moves its callers to v4-3. The descriptor `JsonLayout` and `json.xsl` stay, because upgraded databases have the descriptor. The owner decides. |
