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

* Code that takes the document itself, with `getUserLayoutDOM()` or `getLayout()`, still reads it
  without the lock: `LayoutRESTController`, `FavoritesUtils`, `PortletMarketplaceController` and
  others.
* `HandlerUtils` can still ask the database for a node id while the document is locked, for a node
  whose folders aren't in the user's own layout yet. It did so before.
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
| MOD-I? | Layout. REST controllers and `FavoritesUtils` read the shared layout document from `getUserLayoutDOM()` or `getLayout()` without the lock. **Open.** |
