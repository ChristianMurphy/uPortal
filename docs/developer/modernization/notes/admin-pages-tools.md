# Handoff: more tools as admin pages

Branch `feat/admin-pages-tools` in uPortal and uPortal-start, from `feat/admin-pages-foundation-r2`
(uPortal `5eb96b8`, uPortal-start `f9fc023c`). In uPortal-start the
branch starts from `test/admin-portlet-specs` (`fa627b99`), which has the specs of these portlets,
and repeats the two commits of the foundation. The commit check refuses a merge of the two. It also
refuses `bb08c298`, the last commit of the spec branch, because its subject has 73 characters. The
guide is `docs/developer/admin-pages/README.md`.

## Cache Manager: converted

The page is at `/uPortal/admin/cache-manager` and has the four views of the flow: the list, the
statistics of one cache, and the questions before one cache or all are emptied. Differences from the portlet:

* It says that a cache was emptied.
* The name of a cache that doesn't exist gets 404. The portlet showed empty statistics.
* The Spanish and French texts are new, because the old ones were hard to understand. German,
  Japanese, Latvian, Macedonian and Swedish keep their old texts under the new keys.
* On a phone each cache name has a line of its own. The table was too wide with the text spacing of
  WCAG 1.4.12.

The page uses only `CacheManagementHelper`. `feat/cache-provider-caffeine` (`e8c5ba5`) doesn't
change that class, `CacheDetails` or `CacheStatisticsProvider`. It replaces the code
behind them. With that branch merged into this one, the
module compiles and its 54 tests pass. The page hasn't run on such a portal. There, a cache without a limit
shows 0 as its maximum, and the disk counts are always 0.

The shared stylesheet has one new class, `table-long-names`, for a table of four columns with long
names in the first.

## Portal Administration: converted

It is a page of links to the other tools, for Portal Administrators. The quickstart has it in no tab.
`tenant-portal-administration` is another portlet, a page of JspInvoker, and is unchanged. The page
has only the links that its user may open.

"Manage This Skin" opens the settings in a window over the page, as before. The first version of the
page led to `/p/dynamic-respondr-skin/max/render.uP?pCm=config`, and the review found that this breaks
the page. The skin's portlet is in a region of every page and writes the skin's CSS. In the `CONFIG`
mode it wrote its form there instead, and once more in the main area: four forms and no CSS. The
portlet is the same without this branch, and I haven't tried the address there. The portal's own Configure link in the Options menu uses the window.

## Import/Export: not on this branch yet

It follows separately. The portlet is unchanged here.

## Uploads above 100 KB

A request to `/api/*` or `/admin/*` may hold at most 100000 bytes (`multipart-config` in `web.xml`).
The comment there says that uPortal 5 had the same limit. I haven't run 5.17 for this.

| Where | Answer to a file of 150 KB | What the user sees |
| --- | --- | --- |
| The Import/Export portlet, which posts to `/api/import` (tried on `29f02cb`) | 500 | The portlet says that the upload of the file failed, without a reason |
| A form with a file on an admin page, at `/uPortal/admin/<fname>` (tried on a local build) | 403 | Tomcat's own page with the status 403, in place of the portal |

The second answer comes from the CSRF check. The form has its token in a field, and Tomcat doesn't
read the fields of a request that is too large. No page on this branch has such a form. A page that
gets one has to state the limit next to the field, and a better answer needs a change in the page base.

## SQL Query: not converted, a decision is needed

It isn't a tool for administrators. A site publishes it for a group of users, and its query holds
expressions such as `${userInfo['user.login.id']}`. Each user sees their own rows in a tab. An admin
page would leave only a link in that tab. `SqlQuery.cpd.xml` offers it as a general type of portlet,
and the quickstart doesn't publish it.

I propose a web component with a REST endpoint that gives the rows of one definition. ADR 0012 has
this rule for widgets. The form of the CONFIG mode becomes an admin page. Open question:
the `view` preference names a JSP, which can be a site's own. A component can offer a table and
charts (ADR 0015), and a site's own JSP can't be carried over.

## Snooper: dropping it is proposed

It shows Portal Developers the request that the portal got, its headers, and the languages of the
portal. It is on the Development tab of the quickstart. A browser's developer tools show the
request. They don't show what a proxy changed, such as the scheme, the server name and the remote address.
Tomcat's `RequestDumperFilter` logs those. The portlet is unchanged on this branch.

## Evidence

Local portal on JDK 11 and HSQLDB, Chromium 1243, about 9 GB of memory available.

* The specs of the three portlets and `user-administration.spec.ts`, which empties a cache, passed
  on the old portlets (10 tests). The tests of `cache-manager.spec.ts` then passed on the page, and no selector or
  assertion had to change. New tests cover the page without JavaScript, and 403 for
  student, staff and faculty on each of its URLs.
* Portal Administration had no spec. The new `portal-administration.spec.ts` passed on the portlet and
  then on the page.
* The controller tests cover an administrator, a student and a guest for each GET and POST, and a POST
  without the CSRF token.
* axe finds nothing on the views of both pages. The layout checks find nothing at the six widths. The first
  version failed them at 768 and 1024 pixels (headers in two lines) and at 320 pixels (text
  spacing).
* In Spanish and French, each view fits at the six widths.
* "Empty All Caches" on the running portal took the number of entries from 12060 to 140, and the
  home page and Portlet Administration loaded after that.
* The replay of 2387 requests found one difference, which is now registered. An administrator's
  `/p/cache-manager` redirects to the page. With the entries the replay passes.
* "Layout at 320px, guest" fails here, with a `spill` at the `div` around the login form. It fails the
  same way on `feat/uportal-6` alone (uPortal `29f02cb`, uPortal-start `835cb4c`), 2 of 2 times. In CI,
  Integration run 47599658070 passed on that uPortal-start commit. Chromium is 1243 here, and
  Playwright asks for 1248, which may be the reason. I haven't tried 1248.

## Next step

The owner decides about SQL Query and Snooper. The branch is complete without them. It has the four fixes
of the foundation up to `e5d5aed6a` as cherry-picks.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Portlets | ADR 0012 lists SQL Query as an admin page. It shows data to end users in tabs. | **Proposed.** It becomes a web component with a REST API, and its configuration an admin page. The owner decides. |
| MOD-I? | Portlets | ADR 0012 leaves open whether Snooper is dropped. | **Proposed.** Drop it, with a note in UPGRADING-6.0 about `RequestDumperFilter`. The owner decides. |
| MOD-I? | Layout | The login form is wider than its box at 320 pixels in local runs with Chromium 1243, also without this branch. The baseline records only the form, and the run finds the `div` around it too. | **Open.** CI passed. Look at it again if a CI run finds it. |
