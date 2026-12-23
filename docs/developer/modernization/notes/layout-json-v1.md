# The first version of layout.json works again

Branch `fix/layout-json-v1` in uPortal and uPortal-start, from landing 31. It takes the place of
`refactor/remove-layout-json-v1`, which removed the two addresses. The project owner asked for a repair
if it was small (2026-12-23).

## Cause

`LayoutJsonV1RenderingController` asked for the stylesheet descriptor `DLMMobileColumns`. Commit
`82c78f64e8` (2017-04-18, UP-4347) removed that descriptor and its `mobile-column.xsl` with the mobile
theme. Since uPortal 5.0, `/api/v1/dlm/layout.json` has answered 500 with the default data, and so has
`/layout.json`, which redirects to it.

## The change

The controller uses `DLMTabsColumnsJS`, the descriptor of v4-3. `json.xsl` reads the XML of its
stylesheet, `columns-js.xsl`, and writes the same fields as before. These rules of `mobile-column.xsl`
are in `json.xsl` now:

* A tab lists the portlets of all its columns, in their order.
* A portlet with `hideFromMobile=true` stays out.

`columns-js.xsl` leaves out hidden tabs, which uPortal 4 listed. A descriptor `DLMMobileColumns` in
a site's own database isn't used any more, and such a site gets the same fields from the new stylesheet.

### Impersonation

`mobile-column.xsl` also had a rule for `blockImpersonation`. It never applied to the JSON of uPortal 4,
because `jsonRenderingPipelineContext.xml` didn't pass `userImpersonating` to the stylesheet. An
administrator who impersonated a user got the blocked portlets in the JSON, and the page hid them.

The pipeline has `UserImpersonationTransformerConfigurationSource` now, as the pipeline of the page does.
The first version leaves the blocked portlets out. The source adds its value to the cache key, which
keeps the user's own answer and the administrator's apart in both caches. v4-3 shares the pipeline.
Its only change is `layout.globals.userImpersonation`, which was always `false`. It still lists the
blocked portlets.

### Characters that JSON escapes

A user name or a `mobileIconUrl` with `"` or `\` gave invalid JSON in both versions. Both stylesheets
escape them now. The fix of v4-3 is a commit of its own, which also suits upstream.

## Who reads a layout address

| Client | Address |
| --- | --- |
| uPortal's sitemap page (`jsp/Invoker/sitemap.jsp`) | v4-3 |
| `uPortal-web-components` and `navigation-web-components`, from a search on GitHub | v4-3 by default |
| The web components in `uPortal-webcomponents` | none |
| `Jasig/uMobile-app`, `EsupPortail/ProlongationENT`, from the same search | the first version |

## Evidence

* `LayoutJsonV1StylesheetTest` runs a user's layout through both stylesheets and parses the JSON. Its five
  tests failed before the change to `json.xsl` and pass with it.
* `LayoutJsonV1RenderingControllerTest` tested the v4-3 controller. It tests its own controller now, and
  the names of the two descriptors.
* On a local portal, `/api/v1/dlm/layout.json` answered 500 with the old files and 200 with the new ones.
  `tests/api/layout-json-v1.spec.ts` passed there as guest and as student. It compares the portlets of each
  tab with v4-3, on both addresses, and opens the first portlet and its icon.
* `JsonLayoutImpersonationTest` runs both versions through the beans and caches of
  `jsonRenderingPipelineContext.xml`. Both of its tests fail without the impersonation source.
  `LayoutJsonV43StylesheetTest` and a new test of the first version failed before the escaping.
* On the local portal, an administrator impersonated a user with a blocked portlet in the layout. The
  first version left it out for the administrator and listed it for the user before and after. v4-3 gave both
  the same answer but for `userImpersonation`. The portlet's icon address had `"` and `\`.
* The reviewer compared the old and new stylesheets on one portal. Guest, student and admin got identical
  JSON. The replay on an empty database had 2387 requests and no unexplained difference. Both were
  before the changes for impersonation and escaping.
* The replay on the local portal, repeated after those changes, had no unexplained difference for these addresses, with six new entries. Four
  requests to `/api/groups` and `/api/portlet-list` differed. Earlier tests had used that portal's database,
  and the replay needs a fresh one.

## Proposed LOG row

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I672 | REST | `/api/v1/dlm/layout.json` and `/layout.json` have answered 500 with the default data since 5.0. The descriptor `DLMMobileColumns` went with the mobile theme in 2017 | **Fixed** on `fix/layout-json-v1`. They use the descriptor of v4-3. Upstream has the same fault. |
