# Sign-in without a fragment

When the owner of a fragment has no layout, or one that can't be read, the fragment is missing. That
happens after an import of the profile alone, after a reset, and before the first save.

Before this change, a layout that couldn't be read stopped everyone in the audience from signing in.
After a reset, the merge didn't find the nodes that the user had changed. It dropped the changes, and
the sign-in saved that.

## The change

* `FragmentDefinitionUtils` leaves out a fragment without a layout. With the layout id 0 the fragment
  still shows the system's layout.
* The same rule applies whatever the reason. If the store doesn't find nodes for the owner's profile, it
  reads the system's layout and marks the document. `FragmentActivator` then gives the fragment the layout id
  0. That happens without a layout id, without such a layout, and for a layout without nodes.
* `FragmentActivator` reads the layout with the owner's own profile. It used the system's profile if the
  owner's had no stylesheets. The owner has no layout under that one, so it got the system's.
* `RDBMDistributedLayoutStore` looks for the missing fragment's node ids in the user's own layout. If it
  finds one, it merges a copy and doesn't save. Ids with the layout id 0 don't count: they are changes
  to the system's layout.
* `DistributedUserLayout.isFragmentMissing` marks the merged layout. The user's sessions share that one,
  so the mark is there and not in the session.
* `DistributedLayoutManager` refuses to add, move, delete or update a node of a marked layout. The layout
  API and the favorites API ask first and answer 409. They do so before `addTab` and `changeColumns`
  store the column widths.
* After a refusal, the page loads again and then shows the message. It had already moved or removed the
  portlet.
* After a reset, the export of a user with changes to the fragment has ids such as `u29l1s7` in place of
  paths, as before. It now logs one warning per user, with the owner's name. A first version refused such
  an export. That ended a full export after the type `layout`, and skipped all later types.
* The caches of `LayoutExporter` and `LayoutImporter` don't keep the system's layout as an owner's. They
  live as long as the portal, so an owner's repaired layout wasn't seen until a restart.
* Before a refusal, the layout is read again. So a session gets the fragment back without a new sign-in.

`saveUserLayout` isn't refused. The session's own layout is complete, and a change can only get into it
while the merged layout is complete too.

## Refusing every change

A prototype allowed changes. A new portlet in a column then dropped the position of a portlet that the
user had moved there from the missing fragment. The portal rewrites the order of a column from the page,
and that portlet wasn't on it. Later, a save could be allowed if the ids of the fragment's nodes are the
same before and after.

## Evidence

* `RDBMDistributedLayoutStoreCharacterizationTest` compares the rows and the style preferences before
  and after a sign-in, a save and each refused change. It covers a profile without a layout, a reset, two
  sessions, and users without changes. With parts of the fix taken out, the tests failed.
* On a portal with a complete import of 5.17.9 and without the layout of `fixture-lo`: `fixture-zoe`
  signed in, `addTab` answered 409, and the counts of the stored rows were the same. `student` could add
  a tab. After the import of the owner's layout and a restart, `fixture-zoe` had the changes back and could
  add a tab.
* On a new 6.0 portal, `student` removed a portlet of the Welcome fragment and moved another. Then its
  owner's profile lost its stylesheets, and in a second run the owner's layout lost its nodes. `student`'s
  8 nodes and 2 parameters stayed in both. With the nodes gone, `addTab` answered 409. Once they were
  back, so was the page.
* uPortal-start's `layout-change-refused.spec.ts` moves and removes a portlet in a browser. The API's answer
  409 is a stub there.

The portal runs were on HSQLDB. The review ran the store tests on PostgreSQL 16 and MariaDB 10.11 too,
before the last changes. A portal with several servers wasn't tested.

## Limits

* **After a reset, a new node can have the id of an old one.** The user's name for the old tab then
  appears on the new one. That needs a system layout with a visible tab, or an import with the old ids.
  It could happen before too, if the user didn't sign in between the reset and the owner's save.
* **The page has no notice at sign-in.** Users learn about it when they try to change something. A notice
  would need a change to the theme's XSLT.
* The message of the layout API is in English, Spanish and French, as other new ones are. That of the
  favorites API is in English, as all of its messages are.

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I673 | Layout | An owner without a readable layout kept the fragment's audience from signing in. | **Fixed**. The fragment is left out |
| MOD-I652 | Layout | After a reset of a fragment owner's layout, the next sign-in of a subscriber lost the changes to that fragment. | **Fixed**. They stay until the owner's first save |
| MOD-I674 | Data | An export of a user with changes to a missing fragment has ids in place of paths. Its import fails or loses changes. | Open. The export logs a warning |
| MOD-I675 | Data | The portal can't delete a fragment's definition: `DELETE /api/entity/fragment-definition/...` answers 500, because that type lacks an `IDataDeleter`. | Open. Another audience has the same effect |
| MOD-I676 | Layout | After a user resets the own layout, a second open session that saves brings back the old one. Found by reading. | Open. Older than this change |
| MOD-I677 | Layout | After a reset, a new node of the owner can get a user's change to an old node with the same id. | Open |
| MOD-I678 | Data | The exporter's cache of layouts never expires. `GET /api/entity/layout/<user>` gives an old file after a change: `admin` was exported, got a new tab and was exported again, with the same text. | Open |
| MOD-I679 | Data | A full export skips all later types when one object of a type fails. | Open |

## Decision (MOD-D66)

**Users can sign in while a fragment is missing, but some can't change their layout then.** The project's
owner decided both parts on 2026-12-23.

* A user with changes to a missing fragment can't change the layout until the fragment is back or its
  audience leaves the user out. Users without such changes can. A change can drop the place of a portlet that
  isn't on the page, and the user wouldn't see that.
* After a reset of the owner's layout, users keep their changes until the owner's first save. The known
  risk is that a new node gets the change to an old one with the same id.
