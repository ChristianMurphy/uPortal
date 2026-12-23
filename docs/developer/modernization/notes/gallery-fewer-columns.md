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

* It takes the last columns that the user may delete, if a column that stays can take their
  portlets. A column with a portlet that may not move is skipped, as in 5.17.2. So is one with a
  folder from a fragment, which can't be copied. If only one column takes portlets, it stays.
* Their portlets go to the end of the last column that stays, in the order of the page. If it
  doesn't take them, the next one to its left is tried.
* If the tab doesn't have enough such columns, the answer is 403 and the layout stays as it was. The
  page then shows the message of MOD-I534.

A request with `deleted[]` works as before, with two differences. It used to ignore a refused
move or delete, and a portlet could be lost with its column. That is a 403 now. The user's own
portlets are moved and no longer copied, so they keep their ids and what is stored under them.

### Server or page

The choice is on the server, which is the simplest place. It has the permissions already, and the
old page worked them out again from CSS classes. A page that sends too little can't lose a portlet
this way.

### Where it differs from 5.17.2

There, the portlets went to the first column that takes them, not to the last one that stays. The
method's own comment names the last one, and so did the request for this change.

### Copies of a fragment's portlets

When a layout is loaded, the deletion of a fragment's column comes before the user's moves, and it
takes the fragment's own portlets in it along. A moved portlet would be gone at the next sign-in. So
the user gets a copy of them, as in 5.17.2. A copy has a new id, and later changes in the fragment
don't reach it.

## Evidence

* `RDBMDistributedLayoutStoreCharacterizationTest` has four new tests against a real layout manager
  and HSQLDB, which read the layout again after a new sign-in. They fail without the change.
  `aColumnWithAPortletThatMayNotMoveStays` also fails when the fragment's portlets are moved and not
  copied.
* After the review, two more tests cover a first column that takes no portlets, and a fragment's
  folder in the last column. Both were a 403 although another column could go.
* `UpdatePreferencesServletMissingNodeTest` has two new tests for the refusals, which fail without
  the change.
* `tests/ux/smoke/gallery-columns.spec.ts` in uPortal-start (branch of the same name) goes from three
  columns to two and to one, and checks the message for a failed change. It passes on a local
  portal. All the changes in the table above work there too.

## Left

A portlet can still be lost in one case. A user moves a fragment's portlet from its column to
another, and later removes the column that it came from. It is there until the next sign-in, and
then it is gone, as a trial with Calendar on the Welcome tab showed. `changeColumns` can't see which
column a moved portlet came from. A fix belongs in `PLFIntegrator`, which merges the user's changes
into the fragments. From reading the code, 5.17.2 does the same.

## Upstream

The gallery script and `UpdatePreferencesServlet.changeColumns` of 5.17.3 and later need this.
Upstream needs the restore after a failed action (MOD-I535) first. Without it, a refusal after the
first move leaves the moved portlets in the session, and the next save writes them. `[100, 0]` from
an old page in the browser's cache still gives two columns.

## Proposed LOG rows

| Row | Status |
| --- | --- |
| MOD-I? | Regression since 5.17.3. The Customize panel can't reduce a tab's columns: three to two or one is refused, and two to one keeps the second column at a width of 0. **Fixed** on `fix/gallery-fewer-columns` in both repositories. |
| MOD-I? | DLM. A fragment's portlet that the user moved to another column is gone at the next sign-in after the user removes the column it came from. **Open.** |
