# Keep a layout while a source of groups or attributes fails

**Changed since:** `keep-changes-to-hidden-fragments.md` keeps the changes whatever the reason, so users
can change their layout during an outage. The 409 and `isFragmentMissing` below apply only to a fragment
whose owner's layout can't be read. The notes on failed sources, the attributes of a session and the
caches are as described here.

Branch `fix/keep-layout-while-source-fails` in both repositories, on `staging/landing-39` (15839562c1 and
uPortal-start d269c49067). It fixes MOD-I685 and follows MOD-D66.

## The fault

If LDAP refused the connection at a sign-in, Person Directory left it out. PAGS then said "not a member",
the fragment didn't apply, and the merge dropped the user's changes to it. The sign-in saved that. One
sign-in during a short outage was enough. 5.17.9 does the same.

A second way led to the same loss. The merge also leaves out a portlet that the user has no permission for.
If the permission is for a PAGS group, the user's changes to that portlet were dropped, although the
fragment was there.

## The change

* **A note on the thread.** `SourceFailures` collects the names of the sources that didn't answer, for code
  that opens a recorder. The answers of groups and permissions stay as they were.
  A recorder closes in a `finally`, so the next request on the thread starts without notes.
* **Who writes it.** `FailureNotingMergingPersonAttributeDao` for each source of attributes, the Grouper
  store for each error, and the SmartLDAP store if its tree was never built. Grouper's answer that a person
  or group isn't there is no failure, and neither is a directory without the person.
* **The layout store.** If there is a note, it merges a copy. If the copy differs from the stored layout, it
  saves nothing and sets `isFragmentMissing`. From there everything is as in MOD-D66: the 409, the message,
  and the read before a refusal. It says that a part
  of the page isn't available and that the changes to it are safe, which is true here too.
* **The attributes of a session** come from the sign-in. `SignInAttributes` marks a person who got them
  incomplete, and the store adds the missing ones in one step when all sources answer. It leaves a session
  alone in which an administrator acts as the user.

## Caches

The caches keep an answer together with its note. Without it, the changes would be lost just after the
outage.

| Cache | With a note |
| --- | --- |
| Attributes (900 s) | in `….incomplete` for 60 s, and a hit repeats the note |
| Parents of a member, members of a group (300 s) | the same |
| PAGS membership (300 s) | not cached, worked out again from the attributes |
| Permission checks (180 s, 300 s) | not cached |
| `@RequestCache` | cached with the note for the rest of the request |
| Merged layout (2 h) | in `….incomplete` for 60 s, also while a fragment is missing |

The times are properties of the cache regions. If the caches are filled one after the other, their times
can add up, so an open page can need a few minutes.

## Evidence

* `RDBMDistributedLayoutStoreCharacterizationTest`: the rows before and after a sign-in, a save and a
  refused change, for an audience by group, one by attribute, and a portlet by permission. Each has a
  counterpart without a failure, where the changes go as before. A user without changes can change the
  layout during a failure.
* Unit tests for the note (nesting, an exception, the next use of the thread), each cache, a person who isn't
  in the source, Grouper's answers, and an administrator who acts as the user.
* A 6.0 portal on HSQLDB with a real LDAP server that refuses connections (uPortal-start,
  `tests/directory`): the student keeps the changes, and `addTab` answers 409. By hand on the same portal:
  an open session had the tab back after 61 s, a removed portlet that depends on a permission stayed
  removed, and an administrator who acted as the student lost nothing.

## Limits

* A merging source of a site's own, with sources inside, hides their failures. The guide has the class to
  use.
* If a source always fails for one person, that person can't change the layout until it is repaired. The
  guide says what to look for.
* The merge also removes old entries that have nothing to do with the outage. During one, that user gets 409
  too.
* Grouper was tested with its answers only, not with a server. SmartLDAP has a
  test for a tree that can't be built, and wasn't run on a portal.
* A portal with several servers wasn't tested.

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I685 | Groups | A failed source of groups or attributes at a sign-in deleted the user's changes to a fragment. | **Fixed** on 6.0. Master has the fault too |
| MOD-I? | Groups | `SmartLdapGroupStore` threw a `NullPointerException` if its first groups tree couldn't be built. | **Fixed** |
