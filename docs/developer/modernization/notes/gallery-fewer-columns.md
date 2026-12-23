# Fewer columns in the Customize panel (MOD-I?)

## What happened

A user chooses a page layout with fewer columns than the tab has, under Customize, Layouts. Tried on
a local portal at 386d8d35d1, with a portlet in every column:

| Change | The user's own tab | The Welcome fragment's tab |
| --- | --- | --- |
| 3 columns to 2 | 400, and nothing changes | the same |
| 3 columns to 1 | 400, and nothing changes | the same |
| 2 columns to 1 | 200, and the second column stays with its portlets, with a width of 0 | the same |
| 1 column to 2 | works | not tried |
| 2 columns to 3 | not tried | works |

Before that commit, the first two were a 500, from reading the code. The first new widths were
already stored by then.

## Cause

Up to 5.17.2, `up-layout-preferences.js` sent the columns to delete (`deleted[]`) and the column that
gets their portlets (`acceptor`). `modern-portal-gallery.js` replaced it in 3c1a445170, first
released in 5.17.3. It sends the widths only, and `[100, 0]` for one column.

## The change

The page sends one width for each column that stays. When a request has fewer widths than the tab
has columns and no `deleted[]`, `changeColumns` chooses the columns to delete:

* It takes the last columns that the user may delete, if one of the other columns can take their
  portlets. A column with a portlet that may not move is skipped, as in 5.17.2. If only one column
  takes portlets, it stays.
* Their portlets go to the end of the last column that stays, in the order of the page. If it
  doesn't take them, the next one to its left is tried.
* If the tab doesn't have enough such columns, the answer is 403 and the layout stays as it was. The
  page then shows the message of MOD-I534.

A request with `deleted[]` works as before, with two differences. It used to ignore a refused
move or delete, and a portlet could be lost with its column. That is a 403 now. All portlets are
moved and no longer copied. The user's preferences and window states are stored under the node id,
which a move doesn't change.

### Server or page

The choice is on the server, which is the simplest place. It has the permissions already, and the
old page worked them out again from CSS classes. A page that sends too little can't lose a portlet
this way.

### Where it differs from 5.17.2

There, the portlets went to the first column that takes them, not to the last one that stays. The
method's own comment names the last one, and so did the request for this change.

### A fragment's portlets

A deleted column of a fragment used to take the fragment's own portlets along at the next sign-in,
even when they had been moved out of it. An earlier version of this branch gave the user copies of
them, as 5.17.2 did. A trial on a local portal showed that a copy starts without the user's time zone
in Calendar and without its minimized window. `fix/layout-keep-moved-fragment-portlet` repairs the
cause, so this branch builds on it and moves them.

They are still the fragment's portlets. When its owner later removes one, it goes for the user too. It
also goes when the owner locks it in its original column, since the user removed that column. A copy
would have stayed in both cases.

## Evidence

* `RDBMDistributedLayoutStoreCharacterizationTest` has four new tests against a real layout manager
  and HSQLDB, which read the layout again after a new sign-in. They fail without the change.
* After the review, `aColumnThatTakesNoPortletsGoesBeforeTheOneThatDoes` covers a first column that
  takes no portlets. It was a 403 although another column could go.
* With the move in place of the copy, five more tests cover the ids after three columns became one, a
  fragment's folder, the owner's later changes, a portlet that the user may not see, and a failure
  after the portlets had moved. Three of them fail with the copies.
* `UpdatePreferencesServletMissingNodeTest` has two new tests for the refusals, which fail without
  the change.
* `tests/ux/smoke/gallery-columns.spec.ts` in uPortal-start (branch of the same name) goes from three
  columns to two and to one, and checks the message for a failed change. Then it chooses a layout
  again, which fails with the earlier script. Another test saves a time zone in Calendar and hides its
  content on the Welcome tab. Both are still there after the tab went to one column and two new
  sign-ins.
  They pass on a local portal. All the changes in the table above work there too.

## Left

* A moved portlet doesn't come back after the user loses the permission to see it for a while. The
  sign-in in that time removes the record of the move, and the original column is deleted. A trial on
  HSQLDB with Calendar on the Welcome tab showed it. The user can add the portlet again. The same
  holds for any portlet that was moved out of a removed column, and a repair belongs in
  `PositionManager`.
* The form for the time zone in Calendar's settings doesn't save. `editCalendars.jsp` of
  CalendarPortlet 2.7.4 passes the URL from `portlet:actionURL`, which is escaped already, to Spring's
  `form:form`, which escapes it again. The page has `&amp;amp;pP_action=editPreferences`, and the
  request comes without its action. The test in `gallery-columns.spec.ts` corrects the URL. uPortal
  5.17.9 has the same page, as its quickstart showed on this machine.

## Upstream

The gallery script and `UpdatePreferencesServlet.changeColumns` of 5.17.3 and later need this.
Upstream needs the restore after a failed action (MOD-I535) and
`fix/layout-keep-moved-fragment-portlet` first. Without the restore, a refusal after the first move
leaves the moved portlets in the session, and the next save writes them. Without the other branch, a
fragment's moved portlets are gone at the next sign-in. `[100, 0]` from an old page in the browser's
cache still gives two columns.

## Proposed LOG rows

| Row | Status |
| --- | --- |
| MOD-I? | Regression since 5.17.3. The Customize panel can't reduce a tab's columns: three to two or one is refused, and two to one keeps the second column at a width of 0. **Fixed** on `fix/gallery-fewer-columns-r2` in both repositories. |
| MOD-I? | DLM. A fragment's portlet that the user moved to another column was gone at the next sign-in after the user removed the column it came from, since 2.5. **Fixed** on `fix/layout-keep-moved-fragment-portlet`. |
| MOD-I? | DLM. A fragment's portlet that the user moved to a column of their own returns to its original column after the user removes their own column. **Open** (`notes/layout-keep-moved-fragment-portlet.md`). |
| MOD-I? | DLM. A fragment's portlet that was moved out of a removed column doesn't come back after a sign-in without the permission to see it. **Open.** |
| MOD-I? | Calendar. The time zone in the settings can't be saved, because `editCalendars.jsp` in CalendarPortlet 2.7.4 escapes the form's URL twice. 5.17.9 has it too. **Open.** |
