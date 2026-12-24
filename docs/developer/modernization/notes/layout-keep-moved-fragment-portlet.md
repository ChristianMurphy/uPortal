# A moved fragment portlet is lost with its original column

Branch `fix/gallery-fewer-columns-r3` in uPortal. Its layouts with fewer columns let users reach this
loss from the page, so the repair is on the same branch. It follows the owner's decision to repair
layout data loss (MOD-D63).

## Cause

A user's changes to a fragment are stored as directives: a move in the position set of the folder
that the portlet was moved to, and a deletion in the user's delete set. At
sign-in, `PLFIntegrator.mergePLFintoILF` starts from the fragments as their owners made them, and
applied the deletions first. The moved portlet was still in its original column at that point and
went with it. Its position entry then pointed to a node that was gone, and was dropped too. The
session that made the change still showed the portlet.

`fix/layout-data-loss` (MOD-I529) and its version for upstream, `8b6723e616`, repair another place:
`RDBMDistributedLayoutStore.saveStructure` lost the rows after a deleted portlet when it saved.

## Repair

When `DeleteManager` applies the deletion of a folder, it first takes out the nodes that a position
set names and that the user didn't delete themselves. They wait in an element of the merged document
that isn't part of the user's layout. The position sets then place them as before, with all their
checks. `PLFIntegrator` removes the element at the end with what is left in it.

The stored data and its format are unchanged. A deletion doesn't need to know where a portlet
came from, since the fragment's layout still shows it. I chose this over applying the deletions
last, because the columns' position sets and locks would then have counted the deleted columns.

### Portlets put into a column before its move

The review found one more loss. A user puts a portlet into a fragment's column, moves the column to
another tab, and then removes the old tab. The user's layout kept the portlet under the old tab's
folder, and `PLFIntegrator.mergeFolder` discarded that folder with everything in it.

* `TabColumnPrefsHandler.moveElement` now takes the user's changes to a node along when the node moves
  to another folder. This also helps when the old tab is the user's own.
* For layouts stored before that, `mergeFolder` keeps what a removed folder holds for nodes that are
  still in the layout. It takes the place of the folder, which goes. This also helps when the
  fragment's owner moved the column.

The user's changes to a folder that waits are merged after the position sets. They can take a portlet
from another fragment into the folder. If no position set places the folder, because the owner locked
it or removed the tab, the portlet has to stay where it is.

## Cases

All run in `RDBMDistributedLayoutStoreCharacterizationTest` with the real store, and each result is
read in a new session.

| Case | Result |
| --- | --- |
| The original column or tab is removed | the portlet stays, also at the second sign-in |
| A second portlet was moved too | both stay, in the user's order |
| A column was moved to another tab, and its original tab is removed | the column stays with its portlets |
| Portlets were put into that column before its move | they stay too |
| The owner moves the column with the user's portlet and removes its old tab | the portlet stays, also through export and import |
| A column with a portlet from another fragment can't be on its new tab anymore | the column goes, and the portlet is back in its original column at once |
| Moved back before the column is removed | goes with the column |
| The user deletes the moved portlet, before or after the column | it doesn't come back |
| The column that it was moved to is removed too | goes |
| The owner removes the portlet, or its original column | goes for the user |
| The owner locks the portlet's place | goes. A locked portlet returns to its original column, and the user removed that one |
| The owner locks the removed column against deletion | the column shows again, the portlet stays where the user put it, and the portlets deleted with the column don't come back |
| The user loses the fragment | goes, and comes back with the fragment (`keep-changes-to-hidden-fragments.md`) |
| Export and import | the portlet stays |

This branch left it as it was that a user's deletions are forgotten when a fragment is lost and comes
back. A later one keeps them (`keep-changes-to-hidden-fragments.md`).

## Since when

Since DLM came into uPortal, on 2005-04-20 (`03823b5785`, for 2.5). That commit already applied the
delete set before the position sets. `DeleteManager`, `PLFIntegrator` and `PositionManager` had the same
code in 5.17.9 as this branch's base, apart from one blank line.

## Upstream

The change to `DeleteManager`, `PLFIntegrator` and `TabColumnPrefsHandler` applies to upstream `master` as it is. It doesn't
need another change of this project. The tests are in a class that upstream doesn't have, and an
upstream pull request would need a test of its own.

## Evidence

* `RDBMDistributedLayoutStoreCharacterizationTest`: all its tests pass on HSQLDB, 20 of them for this
  repair. Two of those (moved back, and deleted in the same session) also pass on the old code. They
  guard against bringing back what the user deleted.
* A trial made 700 seeded sequences of moves, additions and deletions, about 8,500 changes, with
  sign-ins in between. The code before the repair lost something in 127 of them, and this one in
  none. In 24 sequences something came back that the user had deleted. Six of them have a portlet
  that the fragment's owner locked against deletion. The other 18 have the fault under "Left".
* In most of these sequences the owner then changed a fragment. After that came two sign-ins, an
  export and import, and one more sign-in. In one sequence the second sign-in gave two portlets
  another order. In 700 further sequences the owner always locked or removed a column or tab, and no
  layout differed. The trial isn't part of the test class.
* The tests of uPortal-layout-impl and its `spotbugsMain` pass.
* On a local portal, with the gallery change added locally, a user moved Calendar to the
  first column of Welcome and chose the full-width layout in the Customize panel. Calendar kept its
  place and its node through two new sign-ins, and stayed away after it was deleted. Before the
  repair, the same steps lost it at the first sign-in.

## Left

A related fault is older than this branch, which doesn't change it. When a user moves a fragment's
portlet to a column of their own and removes that column, the portlet is back in its original column
at the next sign-in. A trial on HSQLDB showed it on both the old and the new code.
`TabColumnPrefsHandler.deleteNode` records deletions for the fragment portlets in a fragment's
column, and not for those in the user's own column.

## LOG rows

| Row | Status |
| --- | --- |
| MOD-I663 | DLM. A fragment's portlet that the user moved to another column was gone at the next sign-in after the user removed the column it came from, since 2.5. **Fixed** on `fix/gallery-fewer-columns-r3`. |
| MOD-I664 | DLM. A fragment's portlet that the user moved to a column of their own comes back to its original column after the user removes their own column. **Open.** |
