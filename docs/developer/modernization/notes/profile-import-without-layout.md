# Imported profiles of users without a layout

`import-profile_v3-2.crn` inserts each new profile with the layout id 1, since b87543b499 (2009-05-07,
3.2). A user without a layout has no row 1 in `UP_USER_LAYOUT`. The sign-in then failed with "No
INIT_STRUCT_ID in UP_USER_LAYOUT" and error 500. This was seen on the 6.0 build. The import script and the
query are the same on `master`.

## The fix

`RDBMUserLayoutStore.getLayoutID` gives 0 when the user has no such layout. The user then reads the
system's layout, as at a first sign-in, and the first save stores a layout. It is one query as before,
with two conditions. Rows that are stored already work too, so sites don't have to repair them.

A user with nodes in `UP_LAYOUT_STRUCT` and no row in `UP_USER_LAYOUT` still gets the error. The first
save would replace those nodes.

**Owners of fragments.** The first version of this fix had a serious fault, which the review found. With
the system's layout in place of the owner's, a subscriber could sign in. The merge then dropped the
subscriber's changes to the fragment, and the sign-in saved that. So `getFragmentLayout` and
`getUserLayoutTuple`, which read an owner's layout for another user, refuse an owner whose layout id
has no layout. The error has the owner's name. For a sign-in it is only in the log of
`FragmentActivator`. The owner can still sign in, and saves a first layout that way.

The second review found two more faults. An owner without a layout, but with style preferences for
layout nodes, still got error 500 at their own sign-in. The portal now skips those preferences there. An
owner's profile without a layout id and without stylesheets is read as the system's profile. The check
then took the system's layout id for the owner's and shut out the fragment's users. It now looks at the
owner's own profile.

The import still writes 1. With 0, a user with a layout would lose it under any profile but `default`:
the import stores the layout for `default` only, and the profiles come first. A test pins this.

## Evidence

On a new 6.0 database (HSQLDB), with the complete export of 5.17.9 and a `respondr` profile for
`fixture-zoe`:

| Check | Without the fix | With the fix |
| --- | --- | --- |
| `admin`, `developer`, `faculty`, `staff` and `student`, who have a profile and no layout, sign in | error 500 | their usual tabs |
| `student` adds a tab and signs in again | not possible | the tab is there |
| `fixture-zoe`, who has a layout, signs in under `default` and under `respondr` | error 500, for another reason (below) | the same layout under both, once the parameter below is deleted |

In a second run, the layout and the style preferences of `fixture-lo`, the owner of a fragment, were
deleted before the start. `fixture-zoe` got error 500, her 24 layout nodes stayed, and the log had the
owner's name. `fixture-lo` signed in and added a tab. After that `fixture-zoe` could sign in without a
restart. She saw the new tab and had lost her changes to the owner's old layout.

A third run kept the owner's style preferences, which have attributes for layout nodes. Without the
change from the second review, `fixture-lo` got error 500 too. With it, everything went as in the second
run.

`RDBMDistributedLayoutStoreCharacterizationTest` has these tests, and the ones about owners and damaged
layouts compare the rows before and after:

* the first sign-in and save with an imported profile, and a layout that is imported after another
  profile;
* a subscriber's sign-in while the owner has no layout. It fails and leaves the rows as they are. The page
  is the same as before once the owner's layout is imported;
* the import and the export of a subscriber while the owner has no layout. Both fail with the owner's
  name;
* the owner's own first save, with style preferences stored;
* a sign-in while the owner's profile has no layout id and no stylesheets;
* nodes without a row in `UP_USER_LAYOUT`.

## Open: an owner with the layout id 0

An owner has the layout id 0 before the first save, and again after a reset of the layout. The fragment
is then the system's layout. A subscriber's next sign-in loses the changes to the fragment: a probe lost
17 rows of `fixture-zoe`. It was so before this fix. An error in that case would shut out everyone in
the fragment's audience, even users without changes. It would also do so for each new owner who has not
saved a layout. That isn't decided yet.

## Also found

* **A portlet parameter without a value.** `saveStructure` calls `getValue().equals` on it, and
  `DistributedLayoutManager` has the same call. The sign-in of a user with that portlet fails when the
  merge changed the layout and saves it. The fixture's `fixture-rich-content` has such a parameter.
* **Style preferences of another profile**, such as column widths. They are stored for one profile. The
  export reads those of `default` only. A user who works under `respondr` loses them. Exporting them
  from `respondr` alone wouldn't help, because the file has no place for the profile, and the import stores
  them for `default`. A profile name on `structure-attribute` and `theme-attribute` could keep both
  sets. By the code, an older portal ignores the name and stores all of them for `default`, where
  a later one replaces an earlier one. So those of `default` would have to come last.

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I? | Layout | After a reset of a fragment owner's layout, the next sign-in of a subscriber loses the changes to that fragment. | Open |
| MOD-I? | Data | After the import of a profile file, a user without a layout got error 500 at sign-in. | **Fixed**. A layout id without a layout counts as none |
| MOD-I? | Layout | A portlet parameter without a value makes the save of a layout with that portlet fail, and with it the sign-in. | Open |
| MOD-I? | Data | An exported layout lacks the style preferences of every profile but `default`. | Open. The file needs a profile name on its attribute elements |
