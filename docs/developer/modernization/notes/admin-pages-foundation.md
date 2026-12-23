# Handoff: the foundation of the admin pages

Branch `feat/admin-pages-foundation-r2` in uPortal and uPortal-start, from `feat/uportal-6` at uPortal
`29f02cb` and uPortal-start `835cb4ca`. ADR 0012 and MOD-D19 turn uPortal's admin portlets into Spring
MVC pages with Thymeleaf. This branch builds what they share and converts the first one, Toggle
Resources Aggregation. The guide is `docs/developer/admin-pages/README.md`. Its section "Converting the next
portlet" is where another session starts.

It replaces the branch `feat/admin-pages-foundation`, with the findings of its review in the commits
they belong to. The first branch also had a fix for web components in dark mode. That fix raises the
browser versions that the components need, so it is on `fix/web-component-dark-mode`. Until it is merged,
the pages have the same dark inputs as the components on a computer in dark mode.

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
* **The fname in the URL**, as in `/admin/<fname>`. A site can publish a portlet more than once, and each
  definition has its own preferences and permissions. The page's own name would not say which one is
  meant. The definitions of the default data keep short URLs this way.
* **The module depends on `uPortal-portlets`**, so that a page can use the helper classes of its portlet
  where they are. Moving them first would touch every admin portlet before its turn.
* **Shadow root for the page's content**, built from HTML without JavaScript. The pages use Bootstrap 6
  and the portal page Bootstrap 5, whose rules would otherwise mix. The way back is one line in
  `layout.html`, once the skin is on Bootstrap 6 as well.
* **A user without permission** gets 403 at `/admin/<page>`, and what the portal does today at `/p/<fname>`:
  the home page.

## Browsers

`docs/SUPPORTED_BROWSERS.md` promises the latest release of Chrome, Edge, Firefox and Safari and the
one before it. In December 2026 these are Chrome 159 and 158, Firefox 162 and 161, and Safari 27.3 and
its predecessor. The document doesn't promise older versions, and Firefox's current ESR is 153.

| Part of a page | Chrome, Edge | Firefox | Safari |
| --- | --- | --- | --- |
| Content (`shadowrootmode`) | 111 | 123 | 16.4 |
| Colors under the pointer and when pressed (`oklch(from ...)`) | 122 | 128 | 18 |

The versions come from `@mdn/browser-compat-data` 8.1.14. In a Firefox before 123, a user sees the
portal page with its navigation and the title bar of the page's portlet, and nothing below the title.
The browser parses the content but doesn't show it. A script of a few lines could move it into a
shadow root there. It isn't written, because no supported browser needs it.

## Evidence

* The spec `tests/ux/admin/toggle-resources-aggregation.spec.ts` passed on the portlet (uPortal
  `29f02cb`, 6 of 6 tests) and then, unchanged, on the page (6 of 6). The test for a browser without
  JavaScript was added after that. Local portal on JDK 11, Chromium 1243.
* `tests/ux/admin/admin-pages.spec.ts` (9 tests) covers what every page has in common: the permalink, a
  form of the old portlet, an fname without a page, the portal page around the page, the two
  stylesheets, 403 for student, staff and faculty, and a guest who signs in and then gets the page.
* A second definition of Toggle Resources Aggregation, `student-copy`, was imported for the group
  Students. The student got 200 for `/admin/student-copy`, and its form posted there. For
  `/admin/toggle-resources-aggregation` the same student got 403, on GET and on POST. Faculty got 403
  for both. `AdminPageDefinitionsTest` has the same case.
* axe with the WCAG 2.1 A and AA rules finds nothing on the page (`tests/a11y`). The checks of MOD-D52
  found nothing at the six widths on the first branch, whose page looks the same.
* The locale API was used by hand on the first branch to see the page in Spanish and in French. The
  link that a tab shows, and the keyboard focus on the notice after a form post, were checked there
  too.
* Seeded faults in templates, each found by `AdminPageTemplatesTest`: `th:utext` and `data-th-utext`,
  `__${name}__`, an inline script, `th:styleappend`, `th:attr`, an address from data in five spellings,
  and a hard-coded fname. Other seeded faults, each found by its own test: a page in `portlet.xml`
  without a controller, and a build that doesn't scale the page's rem lengths.
* The review converted Cache Manager by following the guide, and that worked.

Nobody has looked at a page in Firefox, in Safari or with a screen reader.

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
| MOD-I? | Portlets | ADR 0012 and MOD-D18 plan a data upgrade for converted portlets. Admin pages don't need one, because the portlet's name stays in `portlet.xml`. | **Proposed.** The owner confirms, and ADR 0012 gets a sentence. |
