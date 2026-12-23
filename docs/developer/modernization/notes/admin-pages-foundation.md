# Handoff: the foundation of the admin pages

Branch `feat/admin-pages-foundation` in uPortal and uPortal-start, from `feat/uportal-6` at uPortal
`29f02cb` and uPortal-start `835cb4ca`. ADR 0012 and MOD-D19 turn uPortal's admin portlets into Spring
MVC pages with Thymeleaf. This branch builds what they share and converts the first one, Toggle
Resources Aggregation. The guide is `docs/developer/admin-pages/README.md`. Its section "Converting the next
portlet" is where another session starts.

## The portal page around an admin page

The rendering pipeline makes the header, navigation and footer from the user's layout in two XSLT
steps. The footer has portlets of its own. These ways to get them around a page were looked at:

| Option | For and against |
| --- | --- |
| **Forward the page's content into the pipeline, into the channel of the page's portlet (chosen)** | The pipeline runs as it is, with any skin and layout, and no XSL changes. The page also gets the title bar and the Options menu. Web component channels already render this way. It needs a portlet definition for each page, which exists already |
| Render an empty portal page, cut it in two, and put the content between | Needs a marker in the XSL output, and a second look at the cache of the pipeline |
| Write the header and footer again as Thymeleaf fragments | A second copy of Respondr to maintain. A site's own skin or footer portlets would be missing |
| Load the header and footer with a script | The page wouldn't work without JavaScript |

ADR 0012 mentions the Layout dialect for the shared header and footer. It isn't needed: the frame
isn't a template, and Thymeleaf's own fragments cover `layout.html`.

## Choices for the owner to confirm

* **The portlet's entry stays in `portlet.xml`** with a class that only marks it, as for web
  components. Definitions, permissions, layouts and permalinks then work without a data upgrade or a
  copy tool rule. The other way, one shared descriptor and a rule that rewrites every definition, can
  still be done later.
* **Shadow root for the page's content**, built from HTML without JavaScript. The pages use Bootstrap 6
  and the portal page Bootstrap 5, whose rules would otherwise mix. It needs Firefox 123 or later. The way
  back is one line in `layout.html`, once the skin is on Bootstrap 6 as well.
* **A user without permission** gets 403 at `/admin/<page>`, and what the portal does today at `/p/<fname>`:
  the home page.
* **The CSS target of the web components** is now the first browsers with `light-dark()`, which are
  Chrome 123, Edge 123, Firefox 120 and Safari 17.5 (see the proposed LOG row).

## Evidence

* The spec `tests/ux/admin/toggle-resources-aggregation.spec.ts` passed on the portlet (uPortal
  `29f02cb`, 6 of 6 tests) and then, unchanged, on the page (6 of 6). The test for a browser without
  JavaScript was added after that. Local portal on JDK 11, Chromium 1243, 5 to 9 GB of memory available.
* `tests/ux/admin/admin-pages.spec.ts` (7 tests) covers what every page has in common: the permalink, the
  portal page around it, the two stylesheets, 403 for student, staff and faculty, and a guest who
  signs in and then gets the page. It passed on the same portal.
* axe with the WCAG 2.1 A and AA rules finds nothing on the page (`tests/a11y`).
  The checks of MOD-D52 find nothing at the six widths.
* Checked manually were Spanish and French through the locale API, the page on a system in dark mode, the
  channel on a tab with its link, the permalink while the channel is on a tab, and the keyboard
  focus on the notice after a form post.
* Module tests: `uPortal-admin-pages` 21, with the page's GET and POST as administrator, student and
  guest, and a POST without the CSRF token. SpotBugs has no finding in the three modules, and none
  is in a baseline.
* Seeded faults, each found by its own test with the fault in the message: a template with
  `th:utext`, one with an inline script, style and handler, one with fixed text, one with an unknown message
  key, a page in `portlet.xml` without a controller, a build without the CSS target, and a build that
  doesn't scale the page's rem lengths.

### Runs

All passed. uPortal CI 51231193952 (`d6fab9234`), and uPortal-start CI 51231288489, Integration
51231285792 and HTTP replay 51231288722 (`be48fc313` with uPortal `d6fab9234`). The replay found no
unexplained difference and did not need a new entry, because the portlet definition stays the same.

## Open

* MOD-I56 also concerns the admin pages: a request of the page before can clear the focused channel,
  and the page then renders without its content. The next load shows it. The pages keep the focus in
  the session as the maximized portlets do.
* A form post after the session has ended gets 403 from the CSRF check, like every form of the portal.
* A page whose definition is in maintenance shows the maintenance message, but a form post still
  reaches the controller. Portlet actions behave the same today.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Web components | On a computer in dark mode, the web components had dark inputs on Respondr's light pages, such as the search box. The build turned Bootstrap's `light-dark()` into variables that follow the system's setting. | **Fixed** ("fix(webcomponents): follow the page's color scheme, not the system's"): the CSS target is the first browsers with `light-dark()`. `built-styles.unit.test.ts` fails without it. |
| MOD-I? | Portlets | ADR 0012 and MOD-D18 plan a data upgrade for converted portlets. Admin pages don't need one, because the portlet's name stays in `portlet.xml`. | **Proposed.** The owner confirms, and ADR 0012 gets a sentence. |
