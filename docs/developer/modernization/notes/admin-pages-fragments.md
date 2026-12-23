# Handoff: Attribute Swapper, Fragment Administration and Fragment Audit as admin pages

Branch `feat/admin-pages-fragments-r2` in uPortal and uPortal-start, on top of
`feat/admin-groups-manager-r3`. It replaces `feat/admin-pages-fragments`, which had a search for a
person of its own.

## Differences from the portlets

| Page | Portlet | Page |
| --- | --- | --- |
| Attribute Swapper | An update left an older value on the signed-in person, such as the display name in the header, until the reset | An update replaces what the one before it set |
| Attribute Swapper | The search showed pages of ten results with filters | One table. `PersonLookup.maxResults` (25) limits it |
| Fragment Administration | "Go" without a choice signed an administrator in as a new user `NONE`, and showed others an error | The form says to choose a fragment |
| Fragment Administration | A second choice while acting as another user ended the impersonation | The page says to return first |
| Exit | Signed out a user who had never entered | Does nothing for them, and the bar has no button |
| Fragment Audit | An empty list for a user who isn't an administrator | A sentence says who can see the list |

## Choices for the owner to confirm

* **The bar with the Exit button stays on every page of a fragment's owner.** The foundation shows a
  link in a channel that isn't maximized. `AdminPageChannel` lets a page give its channel other
  markup, and the exit is its first use. An administrator would otherwise need one more click to leave,
  and wouldn't see whose layout they edit.
* **The search for a person is the one that admin pages share** (`PersonLookup` and
  `person-lookup/lookup.html`). It got one thing from the search that was here before: a name for screen
  readers, because the portal page has a search of its own. A user name that the user may not see now
  gets 404, and an attribute that the definition doesn't offer gets 400.
  An account with a `*` in its name can't be opened from the search. That is a known limit.
* **`FragmentAdministrationHelper` stays**, because Portlet Administration asks it for a user's
  fragments.
* **`/api/fragmentList` stays**, because sites can call it. The list is now made in `FragmentOverview`,
  for the API and for the page.

## Spec changes

* Attribute Swapper: the names are row headers, and the column with the arrows is gone. Only the page
  object changed for this.
* Fragment Administration: the empty choice has the value `""` where the portlet had `NONE`. The two
  refusals expect the sentence of the page in place of the portal's error.
* Fragment Audit: the page object no longer waits for `/api/fragmentList`. It finds a fragment by its
  region, and the headings are `h3`. The test for a user who isn't an administrator expects the new
  sentence.
* New tests cover 403, a missing CSRF token, pages without JavaScript, and any Unicode text. Others leave
  through the exit page, press Exit after the session is gone, or post to the exit without an entry.

## Evidence

Local portal on JDK 11 and HSQLDB, Chromium 1243, about 11 GB of memory available.

* The specs passed on the portlets (12 of 12 tests, uPortal `5eb96b8`). With the new tests they
  pass on the pages, together with `admin-pages.spec.ts` (33 of 33).
* axe with the WCAG 2.1 A and AA rules finds nothing on the pages (`tests/a11y`). A script also
  checked the search without a result, the error of an empty choice, and the bar of a fragment's
  owner. With the best-practice rules, one finding is left: on the owner's exit page the same form is
  there twice.
* The layout checks pass at the six widths for every page that an administrator can open directly. The
  bar of an owner was looked at in screenshots.
* The replay found the two redirects of the permalinks and nothing else. They are in the registry. With
  a wrong address in the registry, it reported the difference.
* Each commit compiles alone, with its tests.

After the move to the shared search, one run on JDK 21 covered this branch with Tenant Manager and
Translator on top. All admin specs pass, those of Groups included (190 of 190), and so does axe
(21 of 21). The layout checks pass but for one (47 of 48): the login page at 320 px, which has other
fonts in this container. The replay wasn't run again.

Nobody has looked at the pages in Firefox, in Safari or with a screen reader. Sign-in through CAS wasn't
tried.

## Gaps in the guide

* A channel that has to work on every page. The guide now has a paragraph on `AdminPageChannel`.
* A POST to a page that has only a GET gets 404, where Spring usually answers 405.
* A page whose channel is in the header of the user's layout is on the portal page twice, because both
  places show the same window. The old exit portlet did the same.
* An axe check of a page that needs an earlier step, such as the bar of a fragment's owner.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Fragment Administration | "Go" without a choice signed an administrator in as a new user called NONE. | **Fixed** by the page, which accepts only the owners in its list. |
| MOD-I? | Attribute Swapper | An update left values of the update before it on the signed-in person. | **Fixed** by the page. |
| MOD-I? | Admin pages | A channel that isn't maximized shows only a link, which isn't enough for the Exit button. | **Fixed** with `AdminPageChannel`. The owner confirms the design. |

## Expected conflict

`tests/replay/intended-differences.json` in uPortal-start conflicts with
`refactor/spring-security-6-preparation`. Both branches add entries, and the replay needs the entries of
both.
