# Keep a user's changes to a fragment that the user doesn't see now

Branch `fix/keep-layout-of-missing-person`, on `staging/landing-40` (33c67df6b7). It closes MOD-I531.

## The fault

The merge drops each entry of the user's own layout whose node isn't on the page, and the sign-in saved
that. So one sign-in without a fragment cost the user all changes to it, and the
order of the tabs. A person who was missing from the directory for a day lost them, and so
did somebody who left a group and joined it again. 5.17.9 does the same.

## The decision

Decided by the project's owner on 2026-12-24. The changes stay as long as their node is in the layout of an
existing fragment, whatever the reason that the user doesn't see it. They are back when the user gets
the fragment again, even a year later. Reset My Layout clears them. The other proposal was to keep them
only if the directory doesn't know the person.

## The change

* `HiddenNodes` collects the ids of fragments' nodes that the user's layout names and the
  page doesn't have. `RDBMDistributedLayoutStore` looks each one up in the layouts of all fragments, which
  are cached. If there is one, the store merges a copy, and the user's own layout keeps the entries.
* An entry goes if no fragment has its node: the owner removed it, or the
  fragment is gone. Other entries stay meanwhile. If a folder of a fragment is gone, what the user moved
  into it from other fragments takes its place, as in the merge.
* If a fragment's owner has no layout, all entries for that fragment stay, because the store can't check
  them.
* If a fragment can't be loaded, or has no audience, all hidden entries stay. An id has the owner's user
  id, and the store doesn't get that for such a fragment. A definition without an audience can be one that
  an administrator has switched off for a while. A failed load is logged once for each fragment, and again
  if it fails after a success. It doesn't fail the page of other users.
* The portal writes the order of a column or of the tabs from the page.
  `PositionManager.updatePositionSet` now leaves the nodes in it that the user doesn't see, each after the
  one that it followed.
* A portlet that the user has no permission for is treated the same way.

The database doesn't say which entries are hidden. The store works it out at each read.

## No refusal during an outage

Before, a user with changes to a fragment got 409 for each layout change while a source of groups didn't
answer, or while a group of the audience was deleted (MOD-I685). It protected the changes, because a merge
would have dropped them. Now they stay without it.

With kept entries the refusal would also hit too many people. Somebody who left a fragment years ago still
has entries for it. That person couldn't change the layout in any outage, and not at all while a group of
that fragment's audience is deleted.

So the store no longer refuses in these two cases. A fragment whose owner's layout can't be read still
leads to a 409 (MOD-D66), because the portal can't check its nodes. The second commit has this part, and
it can be left out without the first one changing.

## Evidence

* `RDBMDistributedLayoutStoreCharacterizationTest`: a user leaves two fragments and comes back, with and
  without changes in between. The other tests have the user's own portlet in a hidden column, the order of
  portlets, a portlet moved again, nodes that are gone one by one, an owner without a layout, a fragment for
  others that can't be loaded, one without an audience, a reset, and an export and import while the
  fragment is hidden.
* During an outage, and with a deleted group, a user with changes adds and moves tabs and portlets. The
  changes to the fragment are there afterward.
* uPortal-start's `tests/directory/directory-away.spec.ts` on a portal with an LDAP server that refuses
  connections: `addTab` answers 200 during the outage, and the student has the changes to the shared tab
  back later. It expected 409 before.
* The tests of an outage had an end in which the changes went once the source answered "no". Now they stay
  there.
* In a prototype, the look-up took 0.03 to 0.14 ms of a read that takes 7 to 12 ms, with up to 203
  fragments.

## Limits

* The rows stay in the user's layout without a time limit, and users don't see that they have any.
* While any fragment has no audience or can't be loaded, entries whose node is gone stay too. They go at
  the first sign-in after that. Until then they have no effect on the page.
* Changes that were dropped before the upgrade don't come back.
* An owner can give a new node the id of an old one after a reset (MOD-I677). The user's old change then
  applies to the new node. The entries live longer now, so that can happen later than before.
* Tested on HSQLDB and PostgreSQL 16. A portal with several servers wasn't tested.

## A retention period (MOD-I755)

This change doesn't build one, and the database doesn't record when a user last had a fragment.
`UP_LAYOUT_STRUCT` and `UP_LAYOUT_PARAM` have no date, and the only date in `UP_USER` is that of the last
added portlet. The raw events have the user's groups at each sign-in, but the portal purges them, so they
can't answer for a year. A retention period needs one new date for each user and fragment: the first
sign-in without it. A small table would do. The date shouldn't go on the entries in `UP_LAYOUT_PARAM`,
because the portal reuses an entry of an order for another node. The store would write the date when a
fragment becomes hidden, and delete it when the fragment is back. An outage must not start the period.
The design isn't in the way: each read already knows the hidden nodes, and
`HiddenNodes.removeChanges` removes the ones that it is given. It would run at the user's next sign-in, so
accounts that nobody uses need a job of their own. Changes that were hidden before such an upgrade have no
date, and their period can only start then.

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I531 | Layout | A user's changes to a fragment were dropped at the first sign-in without it. | **Fixed** on 6.0. They stay as long as their node is in a fragment. 5.17.9 has the fault too |
