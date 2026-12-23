# Layout actions that fail (MOD-I534, MOD-I535)

## MOD-I535: the session kept half of a failed action

A layout action changes the session's layout first and saves it last. When a step failed, the steps
before it stayed in the session, and the next action's save wrote them. Examples: `changeColumns`
had deleted one of two columns, or a move to an empty tab had added its column.

`UpdatePreferencesServlet` now calls `loadUserLayout(true)` when an action fails after its first
change. That drops the session's copy and the cached one and reads the saved layout again. If the
reload fails too, that is logged and the action's own answer stays.

`changeColumns` also answered 200 when its save failed. It now answers 500 with the same body as
the other actions.

## MOD-I534: the page didn't say so

`modern-layout-preferences-persistence.js` wrote its message into an element that no template has.
It now adds the message to the page itself, as a Bootstrap alert with `role="alert"` and a labeled
close button. It stays until the user closes it, because the page still shows the change that
wasn't saved. The text comes from the key `error.persisting.layout.change`, whose old text
("Error persisting layout change") didn't say what to do. English, Spanish and French are new.
Latvian keeps its old text, and other languages show the English one.

A portlet that can't be moved already has its own dialog, so that call turns the message off.

## Evidence

* `changeColumnsThatFailsPartWayLeavesTheLayoutAsItWas` runs `changeColumns` against a real layout
  manager and HSQLDB. The second of the two columns to delete doesn't exist. Without the fix, the
  session has one column left and not two.
* `UpdatePreferencesServletMissingNodeTest` fails without the fix for a move to an empty tab, and
  for a failed save after a move, a delete and `changeColumns`.
* `tests/ux/smoke/layout-action-error.spec.ts` in uPortal-start (branch of the same name) answers
  the page's request with a 500 and looks for the message in the three languages.
* A bare page in Chromium 1243 loaded only the changed scripts, and every POST got a 500. The old
  scripts don't show an alert. The new ones do. It is still there after six seconds, and its
  button closes it.

## Left

* `renameTab` and `chooseSkin` also save values outside the layout (`setLayoutAttribute`), which a
  failed layout save doesn't take back. Those rows are saved on their own, as before.
* The scripts for favorites and ratings have their own messages, which disappear after five
  seconds and have no `role`.

## Proposed LOG rows

| Row | Status |
| --- | --- |
| MOD-I534 | **Fixed** on `fix/layout-action-errors` in both repositories. |
| MOD-I535 | **Fixed** on `fix/layout-action-errors`. |
| MOD-I? | UI. `window.up.notify` shows a message for five seconds without a `role`, so a screen reader doesn't read it. **Open.** |
