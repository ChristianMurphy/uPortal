# A moved fragment portlet is lost with its original column

Branch `fix/layout-keep-moved-fragment-portlet` in uPortal, from `staging/landing-29`. It lands before
or together with `fix/gallery-fewer-columns`, whose layouts with fewer columns let users reach this
loss from the page. It follows the owner's decision to repair layout data loss (MOD-D63).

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
  still in the layout.

## Cases

All run in `RDBMDistributedLayoutStoreCharacterizationTest` with the real store, and each result is
read in a new session.

| Case | Result |
| --- | --- |
| The original column or tab is removed | the portlet stays, also at the second sign-in |
| A second portlet was moved too | both stay, in the user's order |
| A column was moved to another tab, and its original tab is removed | the column stays with its portlets |
| Portlets were put into that column before its move | they stay too |
| Moved back before the column is removed | goes with the column |
| The user deletes the moved portlet, before or after the column | it doesn't come back |
| The column that it was moved to is removed too | goes |
| The owner removes the portlet, or its original column | goes for the user |
| The owner locks the portlet's place | goes. A locked portlet returns to its original column, and the user removed that one |
| The owner locks the removed column against deletion | the column shows again, the portlet stays where the user put it, and the portlets deleted with the column don't come back |
| The user loses the fragment | goes. If the fragment comes back, it is as its owner made it |
| Export and import | the portlet stays |

The user's deletions are forgotten when a fragment is lost and comes back. That is how it was before
(`fragmentThatWasRemoved`), and this branch leaves it.

## Since when

Since DLM came into uPortal, on 2005-04-20 (`03823b5785`, for 2.5). That commit already applied the
delete set before the position sets. `DeleteManager`, `PLFIntegrator` and `PositionManager` had the same
code in 5.17.9 as this branch's base, apart from one blank line.

## Upstream

The change to `DeleteManager` and `PLFIntegrator` applies to upstream `master` as it is. It doesn't
need another change of this project. The tests are in a class that upstream doesn't have, and an
upstream pull request would need a test of its own.

## Evidence

* `RDBMDistributedLayoutStoreCharacterizationTest`: all 45 tests pass on HSQLDB, 17 of them new. On
  the old code, 15 of the new ones fail. The other two (moved back, and deleted in the same session)
  pass on both, and guard against bringing back what the user deleted. The tests for a column
  with portlets put into it also fail on the first version of the repair (`7b72326617`).
* A trial made 700 seeded sequences of moves, additions and deletions, about 8,500 changes, with
  sign-ins in between. The code before the repair lost something in 127 of them. The first version
  lost something in 12, and this one in none. In 24 sequences something came back that the user had
  deleted, in the same 24 with the first version. Six of them have a portlet that the fragment's
  owner locked against deletion. The other 18 have the fault under "Left". The trial isn't
  part of the test class.
* The tests of uPortal-layout-impl and its `spotbugsMain` pass.
* On a local portal, with `fix/gallery-fewer-columns` added locally, a user moved Calendar to the
  first column of Welcome and chose the full-width layout in the Customize panel. Calendar kept its
  place and its node through two new sign-ins, and stayed away after it was deleted. Before the
  repair, the same steps lost it at the first sign-in.

## Left

A related fault is older than this branch, which doesn't change it. When a user moves a fragment's
portlet to a column of their own and removes that column, the portlet is back in its original column
at the next sign-in. A trial on HSQLDB showed it on both the old and the new code.
`TabColumnPrefsHandler.deleteNode` records deletions for the fragment portlets in a fragment's
column, and not for those in the user's own column.

## Proposed LOG rows

| Row | Status |
| --- | --- |
| MOD-I? | DLM. A fragment's portlet that the user moved to another column was gone at the next sign-in after the user removed the column it came from, since 2.5. **Fixed** on `fix/layout-keep-moved-fragment-portlet`. It replaces the open row that `notes/gallery-fewer-columns.md` proposes. |
| MOD-I? | DLM. A fragment's portlet that the user moved to a column of their own comes back to its original column after the user removes their own column. **Open.** |
