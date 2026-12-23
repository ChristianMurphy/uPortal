# Handoff: a maximized portlet without its content after sign-in

Branch `fix/page-after-sign-in-r2` in uPortal and uPortal-start, from `staging/landing-29` (`581382298` and
`9c7513f92`). It replaces `fix/page-after-sign-in`, which kept the id in a `ThreadLocal`.

## Cause

A user could sign in, open a maximized portlet at once and get a portal page without the portlet.
This happened with portlets that the user's layout lacks. The title of the page was the text
`{up-portlet-title()} | uPortal`. Opening it again gave the same page until the end of the session.

A session has one `TransientUserLayoutManagerWrapper` for all of its requests. It kept the
id of the portlet to add to the layout in one field. `UserLayoutParameterProcessor` clears this field at the start of
each `*.uP` request, and then sets it when the request is for a maximized portlet.
`TransientUserLayoutXMLEventReader` reads it later, when the layout is rendered.

After sign-in the home page still sends requests for its portlets, such as the resource request that gets the
alerts. When one of them cleared the field between those two steps, the layout had no portlet. The structure
cache then kept this layout under the key of the maximized page.

Sign-in isn't needed for this. Any request of the session that overlaps with the page can cause it, such as those of
the page the user just left. Another author saw it that way in 9 of 16 opens of Toggle Resources
Aggregation and 2 of 16 of User Administration, and in none once the requests had finished.

It also went wrong the other way round. `/api/v4-3/dlm/layout.json` renders the layout without
`UserLayoutParameterProcessor`, so it never clears or sets the field. It read what an earlier request had left
there. Its answer could contain the maximized portlet, and the cache kept that too.

## Change

The id is an attribute of the request, which the layout manager reaches through Spring's
`RequestContextHolder`. It ends with the request. A request that doesn't set it has none, whatever ran before on the
same thread. A forward keeps it. Without a request, such as in an export, there is no id.

The first version kept the id in a `ThreadLocal`. A request for `layout.json` could then find the id of an earlier
page of the session that ran on the same thread.

## Evidence

Local portals on JDK 11 and HSQLDB, Chromium 1243. In the first column of numbers a browser signs in and
at once opens Fragment Audit or User Administration, 24 times each. In the second, a script requests
the page and `layout.json` together in a new session, 40 times for each portlet.

| uPortal | Page without its portlet | Portlet in `layout.json` |
| --- | --- | --- |
| 5.17.9 | 5 of 48 | 71 of 80 |
| `feat/uportal-6` (`29f02cbd4`) | 10 of 48 | 67 of 80 |
| `staging/landing-28` | 15 of 48 | 71 of 80 |

Each page without its portlet was the same when it was opened again.

The locks of landing 28 don't change this. `fix/layout-action-errors-r2` (`386d8d35d`) locks the layout
actions, and doesn't touch this field. It was read and not run.

On `staging/landing-29` (JDK 21), with each version of the layout manager in the same portal:

| Version | Page lost beside 8 requests for alerts | Portlet in `layout.json` after 1, 5, 12 and 30 pages |
| --- | --- | --- |
| One field | 13 of 15 | 10, 10, 10 and 10 of 10 |
| `ThreadLocal` | 0 of 15 | 0, 1, 9 and 10 of 10 |
| Request attribute (this branch) | 0 of 15 | 0, 0, 0 and 0 of 10 |

`/api/v1/dlm/layout.json` answers 500 with all three, as before.

`tests/ux/smoke/overlapping-requests.spec.ts` in uPortal-start does the first column, and 30 pages of the
second, three times each. The 30 pages found both older versions in 15 of 15 tries. With this branch the final
spec passed 48 of 48.

A forward to an admin page was tried in a scratch merge with `feat/admin-pages-tools` (`93c1f89c7`). Cache Manager
and Toggle Resources Aggregation kept their content in 80 of 80 opens, half of them beside 8
requests for alerts. `layout.json` didn't have them afterwards.

`TransientUserLayoutManagerWrapperTest` has a test for each of these: another request that clears or sets the id,
the next request on the same thread, a forward, another layout manager and no request. Four of its seven tests fail with
the one field, and two with the `ThreadLocal`.

## Not changed

`TransientUserLayoutManagerWrapper.getSubscribeId` looks an fname up and then adds it, without a lock. Two requests
that open a portlet for the first time in a session can give it two ids. Both ids lead to the portlet, so each page should
show it. A user could see another `ctf` number in the URL, and a window state that one of the two
pages doesn't share. This comes from reading the code. It wasn't tried.

## Proposed LOG row

This is MOD-I56. Its Issue text is right for the page. Proposed additions:

| ID | Area | Add to Issue | Status |
| --- | --- | --- | --- |
| MOD-I56 | Rendering | The structure cache keeps the page without the portlet until the session ends. In reverse, `/api/v4-3/dlm/layout.json` could contain the portlet of an earlier page, because it reads the id without resetting it. uPortal 5.17.9 has both faults. | **Fixed** on `fix/page-after-sign-in-r2`: the id belongs to the request, and `overlapping-requests.spec.ts` checks both. Upstream candidate. The waits in the tests can stay. |
