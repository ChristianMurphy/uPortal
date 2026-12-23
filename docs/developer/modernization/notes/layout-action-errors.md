# Layout actions that fail (MOD-I534, MOD-I535)

## MOD-I535: the session kept half of a failed action

A layout action changes the session's layout first and saves it last. When a step failed, the steps
before it stayed in the session, and the next action's save wrote them. Examples: `changeColumns`
had deleted one of two columns, or a move to an empty tab had added its column.

Every layout action of `UpdatePreferencesServlet` now runs inside `changeLayout`. When the action
fails, that method calls `loadUserLayout(true)`, which drops the session's copy and the cached one
and reads the saved layout again. An exception always counts as a failure. An answer of 400 or
above counts only if the layout's cache key changed. A refused move doesn't change the layout, and
all guests share one, so a reload would be wasted there.

If the reload fails too, that is logged and the action's own answer stays. The session is then
without its own layout. Another session of the user can cache the merged layout before the next
change, and that change failed with a `NullPointerException`. `DistributedLayoutManager` now loads
the session's layout again in that case.

### Lock

The reload also drops what another request of the same session has changed and not saved. So the
actions of one session now run one after the other, with the session's preferences manager as the
lock, which no other code uses as one. The order is the preferences manager, the shared document, the layout
manager and then the database rows (`layout-shared-document-locks.md`).

The layout manager's own monitor can't be that lock. It would then come before the document, while
`updateNode` takes the document first. The other order brings back the circle with MOD-I406 that
`layout-shared-document-locks.md` describes.

This covers MOD-I574 for two layout actions of one session. A page that is rendered at the same
moment can still load the layout again during an action. That part of the row isn't fixed.

### Other changes

`addTab` saved the new tab first and its columns later. A failure in between left an empty tab. It
now checks the widths first (400 for anything but a number of up to four digits, with or without a
fraction) and saves once, at the end. `removeFavorite` stops at the first copy that it can't
delete. It went on, and could answer 403 with the text of a success.

`changeColumns` also answered 200 when its save failed. It now answers 500 with the same body as
the other actions.

## MOD-I534: the page didn't say so

`modern-layout-preferences-persistence.js` wrote its message into an element that no template has.
It now adds the message to the bottom of the window, as a Bootstrap alert with `role="alert"` and a
Close button. Closing it puts the focus back where it was, or on the page's content. It stays until the user closes it, because the page still shows the change that
wasn't saved. The text comes from the key `error.persisting.layout.change`, whose old text
("Error persisting layout change") didn't say what to do. English, Spanish and French are new.
Latvian keeps its old text, and other languages show the English one. An answer of 200 that isn't
JSON, such as a sign-in page, now counts as not saved.

A portlet that can't be moved already has its own dialog, so that call turns the message off.

### Values outside the layout

Column widths are stylesheet preferences. They have their own rows, which a reload of the layout
doesn't take back. `changeColumns` was the real case: it wrote the widths before the save, and
didn't check them. With widths of 25 and 5000 digits it answered 500, and the first width was
already stored. An invalid width now gets a 400, as in `addTab`. The widths are written after the save.
It also answers 400 when a column has no width. The mark that a fragment's column has the user's own
width is part of the layout, and is still set before the save.

`renameTab` writes its value after the save, and `chooseSkin` has one write only. Neither needs a
restore.

## Evidence

* `changeColumnsThatFailsPartWayLeavesTheLayoutAsItWas` runs `changeColumns` against a real layout
  manager and HSQLDB. The second of the two columns to delete doesn't exist. Without the fix, the
  session has one column left and not two.
* `UpdatePreferencesServletMissingNodeTest` and `UpdatePreferencesServletTest` have a test for each
  failure described above. Nine of them
  fail on the first version of this branch.
* `aChangeAfterAFailedReloadReadsTheSessionsOwnLayoutAgain` covers the session without its own
  layout, against HSQLDB.
* `tests/ux/smoke/layout-action-error.spec.ts` in uPortal-start (branch of the same name) answers
  the page's request with a 500 or a 200 with HTML, and looks for the message in the three
  languages.
* A bare page in Chromium 1243 loaded only the changed scripts, and every POST got a 500 or a 200
  with HTML. The new scripts show the alert at the bottom for both, with a visible Close button, and
  closing it moves the focus back.

## Left

* `updateAttributes` still writes its structure attributes before the save. From reading the code, not
  tried.
* `FavoritesService`, `FavoritesEditController` and `UserLocaleHelper` change the layout or load it
  again outside the action lock. An action that fails at that moment can still drop their unsaved
  change.
* The scripts for favorites and ratings have their own messages, which disappear after five
  seconds and have no `role`.

## Proposed LOG rows

| Row | Status |
| --- | --- |
| MOD-I534 | **Fixed** on `fix/layout-action-errors-r2` in both repositories. |
| MOD-I535 | **Fixed** on `fix/layout-action-errors-r2`. |
| MOD-I574 | Still **open**, add: two layout actions of one session no longer overlap (`fix/layout-action-errors-r2`). A render that loads the layout again during an action still can. |
| MOD-I603 | API. `FavoritesService`, `FavoritesEditController` and `UserLocaleHelper` change the layout outside the action lock of `UpdatePreferencesServlet`, and a failing action can drop their unsaved change. **Open.** |
| MOD-I604 | API. `updateAttributes` writes its structure attributes before the layout's save, and a failed save doesn't take them back. **Open.** |
| MOD-I605 | UI. `window.up.notify` shows a message for five seconds without a `role`, so a screen reader doesn't read it. **Open.** |
