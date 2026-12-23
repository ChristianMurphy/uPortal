# Locks on the shared layout document (MOD-I569, MOD-I570)

`layout-concurrent-edit-of-shared-layout.md` explains the shared document and why a DOM can't be
read while another thread changes it.

## The change

* Every method of `DistributedLayoutManager` that reads or changes the shared document now holds
  its monitor: `updateNode`, `getNode`, `getParentId`, the sibling and child methods, the `can...`
  checks, `getSubscribeId` and the rest. `addNode`, `moveNode` and `deleteNode` make their check
  and their change in one locked block, so another session can't act between them.
* `UserPrefsHandler.setUserPreference` has a new variant that finds the node and sets the
  attribute under the lock. `UpdatePreferencesServlet` uses it.
* `SimpleLayout`, the view of the document that `getUserLayout()` gives, locks each read.
* Rendering reads the document through `getUserLayoutReader()`, a StAX reader over the DOM. The
  whole render used to pull from it, for as long as the page took. The method now reads every
  event into a list under the lock and returns a reader over the list. The render was going to
  read each event anyway, so nothing is copied twice, and the lock is held only for the reading.

## Lock order

1. The shared document.
2. The session's `DistributedLayoutManager`.
3. Database rows.

`updateNode` was `synchronized`, so it held the second when it asked for the first. That could have
closed a circle with MOD-I406:

* Request 1 has locked a row and waits for a manager.
* Request 2 has that manager and waits for the document.
* Request 3 has the document and waits for the row.

It now takes the document first. A thread that holds database rows calls only `getUserLayout()`
(`StylesheetUserPreferencesServiceImpl` is the only such caller). That method takes the manager and
not the document. The tests check that a waiting call doesn't hold its manager.

`addNode` gets its new node id from the database before it takes the document, so in the
common case it doesn't keep the document locked while it waits for a row (MOD-I363).

## Evidence

* `readsAndUpdatesWaitWhileAnotherSessionHoldsTheSharedLayout`: while the test locks the document,
  18 methods must wait for it. With the old layout manager, none of them does.
* `aRenderDoesNotSeeAnotherSessionsLaterChange`: a tab added after `getUserLayoutReader()` returned
  isn't in what the reader gives. With the old one it is.
* The cost, for a layout with 20 tabs and 600 portlets (5014 events), 2000 runs on a busy machine, in microseconds:

  | What | Median | 99th percentile |
  | --- | --- | --- |
  | Create the old reader and read it | 1027 | 8064 |
  | `getUserLayoutReader()`, the time the lock is held | 1084 | 9417 |
  | `getUserLayoutReader()` and read the list | 1207 | 9964 |
  | Copy the DOM instead (`cloneNode`) | 1032 | 10508 |

  So a render takes about 0.2 ms longer, and other sessions of the same user wait about 1 ms.
  A DOM copy would cost its 1 ms on top of the reading.
* The stress loop of `test/layout-concurrent-edit-stress`, extended with `updateNode`, `moveNode`,
  a preference, the reads and a whole read of the layout. 4 sessions added 3000 tabs in 150 rounds.
  Every call succeeded, no thread hung, and each tab was in its folder's list. The old code passed
  that run too, so what the loop shows is that the new locks don't deadlock. It isn't in the branch.

## Left

* `LayoutRESTController` and `PortletMarketplaceController` call `userLayoutStore.getUserLayout`.
  They get a merged document of their own and not the shared one. The merge works on the user's own
  layout (the PLF) of the session, and may save it
  (`RDBMDistributedLayoutStore._getUserLayout`), without the layout manager's monitor. It did so
  before this branch.
* `addNode`, `moveNode`, `deleteNode` and `setUserPreference` change the PLF with only the document
  locked. `updateNode` alone takes the manager's monitor too. A forced reload of the layout in the
  same session replaces the PLF, and the review saw one during `addNode` cause a
  `NullPointerException` in `HandlerUtils.getPLFNode`. The branch doesn't change this either.
* Some database calls run while the document is locked. `HandlerUtils` already asked for a node id
  that way, for a node whose folders aren't in the PLF yet. New with this branch are the calls in
  `updateNode` and `setUserPreference`: `EditManager` asks for the ids of an edit set and an edit,
  and `updateNode` also reads the fragment's node (`getFragmentNodeInfo`). If such a call waits for
  a row, as in the hang of MOD-I406, every session of the user waits for the document. Before, only
  the one session waited.
* A sign-in can drop the cached document between the moment a method takes it from the cache and
  the moment it has the lock. The change is then in the user's own layout, and the page shows it
  after the next load of the layout. `addNode` already behaved this way.
* `getPreviousSiblingId` steps with `getNextSibling` when it skips a node that isn't an element. The
  layout has only elements there, so it doesn't matter today.

## Proposed LOG rows

| Row | Status |
| --- | --- |
| MOD-I569 | **Fixed** on `fix/layout-shared-document-locks`: a render reads the document's events under the lock and then works from that list. Test `aRenderDoesNotSeeAnotherSessionsLaterChange`. |
| MOD-I570 | **Fixed** on `fix/layout-shared-document-locks`. Test `readsAndUpdatesWaitWhileAnotherSessionHoldsTheSharedLayout`. |
| MOD-I406 | **Open**, add: since `fix/layout-shared-document-locks`, `updateNode` and `setUserPreference` keep the shared document locked during database calls. A hang through `updateNode` then blocks all of the user's sessions and not only one. |
| MOD-I? | Layout. `LayoutRESTController` and `PortletMarketplaceController` merge into the session's PLF through `userLayoutStore.getUserLayout`, and may save it, without the layout manager's monitor. Older than `fix/layout-shared-document-locks`. **Open.** |
| MOD-I? | Layout. `addNode`, `moveNode`, `deleteNode` and `setUserPreference` change the session's PLF without the layout manager's monitor, which only `updateNode` takes. A forced reload in the same session during `addNode` gave a `NullPointerException` in `HandlerUtils.getPLFNode`, called from `DistributedLayoutManager.addNode`. Older than `fix/layout-shared-document-locks`. **Open.** |
