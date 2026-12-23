# Handoff: a maximized portlet without its content after sign-in

Branch `fix/page-after-sign-in` in uPortal, from `staging/landing-28` (`c51b38e1c`).

## Cause

A user could sign in, open a maximized portlet at once and get a portal page without the portlet.
This happened with portlets that the user's layout lacks. The title of the page was the text
`{up-portlet-title()} | uPortal`. Opening it again gave the same page until the end of the session.

A session has one `TransientUserLayoutManagerWrapper` for all of its requests. It kept the
id of the portlet to add to the layout in one field. `UserLayoutParameterProcessor` clears this field at the start of
every request that renders, and then sets it when the request is for a maximized portlet.
`TransientUserLayoutXMLEventReader` reads it later, when the layout is rendered.

After sign-in the home page still sends requests, such as the one for `layout.json`. When one of
them cleared the field between those two steps, the layout had no portlet. The structure
cache then kept this layout under the key of the maximized page.

It also went wrong the other way round. The answer to `layout.json` could contain the maximized
portlet, and the cache kept that too.

## Change

The field is a `ThreadLocal`, so each request has its own value. A request sets the value and reads the layout on
the same thread. Every request that renders sets it first, so a value from an earlier request isn't used.

## Evidence

Local portals on JDK 11 and HSQLDB, Chromium 1243. In the first column of numbers a browser signs in and
at once opens Fragment Audit or User Administration, 24 times each. In the second, a script requests
the page and `layout.json` together in a new session, 40 times for each portlet.

| uPortal | Page without its portlet | Portlet in `layout.json` |
| --- | --- | --- |
| 5.17.9 | 5 of 48 | 71 of 80 |
| `feat/uportal-6` (`29f02cbd4`) | 10 of 48 | 67 of 80 |
| `staging/landing-28` | 15 of 48 | 71 of 80 |
| `staging/landing-28` with this change | 0 of 48 | 0 of 80 |

Each page without its portlet was the same when it was opened again.

The locks of landing 28 don't change this. `fix/layout-action-errors-r2` (`386d8d35d`) locks the layout
actions, and doesn't touch this field. It was read and not run.

`TransientUserLayoutManagerWrapperTest` lets a second thread clear or set the id between the two
steps. Both tests of this fail with the old field.

## Proposed LOG row

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Rendering | A maximized portlet that isn't in the user's layout could come without its content right after sign-in, and stayed so for the session. The requests of a session shared one field for the portlet to show, and the structure cache kept the wrong layout. uPortal 5.17.9 has the same fault. | **Fixed** on `fix/page-after-sign-in`: each request has its own value. |
