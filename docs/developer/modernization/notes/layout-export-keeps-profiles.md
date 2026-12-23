# Exports no longer store default profiles (MOD-I154)

`LayoutExporter` looked up the user's `default` profile with `getUserProfileByFname`, which stores a
copy of the system user's profile when the user has none. `dataExport` asks for the layout of every
user who doesn't own a fragment, so it stored one for each such user, with or without a layout. The
export has used this lookup since uPortal ccacbde980 (2009-10-20, 3.2.0-SNAPSHOT), so upstream has the
fault too.

## The fix

`IUserLayoutStore.readUserProfileByFname` gives the same profile without storing it. Its profile id
is -1, and its layout id is the one that the stored copy would have had, which is the layout of the
user's other profiles. Without that id, the export of a user who has only a `respondr` profile would
hold the system's layout. The method has a default that calls `getUserProfileByFname`, so an
adopter's own layout store still compiles and behaves as before.

The store writes nothing for such a profile. It used to raise `UP_USER.NEXT_STRUCT_ID` for a user with
layout rows and no layout id.

The review found cases that the first version missed:

* **A `default` profile with the layout id 0**, as older exports stored it, for a user whose first save
  was under another profile. Only that other profile gets the layout id 1. The export held the
  system's layout. It now takes the layout id of the user's other profiles. A sign-in under `default`
  still reads the system's layout, as before, and a test pins that.
* **The owners of fragments.** The export of a subscriber looks up their layouts
  (`getUserLayoutTuple`), which stored a `default` profile for an owner without one. Reading the
  layout's style preferences did so too, through `FragmentActivator`. The lookup is now read-only and
  leaves them out, because its callers only use the layout. It keeps the layout id of the stored
  `default`, since `FragmentActivator` shows that layout.

One export has one cache of layouts. A read-only profile has a key of its own there, because an owner's
export and a subscriber's lookup of the same owner can need different layouts.

## Limits

* The export has the style preferences of `default` only, such as column widths. A user or owner whose
  layout is under another profile loses them in the file. It was so before.
* A layout node can come from a fragment that was removed since. For its former owner, the lookup
  merges the layouts of the other fragments, and `FragmentActivator` can still store a `default`
  profile for an owner without one. A probe test showed it, and the review saw two
  such rows. No test in the repository covers it.
* An export that runs during a user's very first save can hold the system's layout: the layout rows and
  the profile's layout id are read one after the other.

## Evidence

| Check | Result |
| --- | --- |
| `RDBMDistributedLayoutStoreCharacterizationTest`, for users and owners whose `default` profile is missing or empty | the rows are the same before and after. The exported layout is the user's own where a profile has one. Each test fails without its fix |
| Import of the layout of a user who had only another profile | the page is the same, apart from the numbers of the user's own nodes, which every import assigns again |
| `dataExport` of all 14 types on a database that 5.17.9 had created and filled (HSQLDB) | no row and no sequence of its 90 tables changes. As a control, the build without the fix adds eight rows to `UP_USER_PROFILE` and moves its counter |
| The same on a database after 5.17.9's exports, with eight `default` profiles of layout id 0, a user whose layout is under `respondr` only, and an owner without `default` | no row and no sequence changes, and that user's file has the user's own layout. As a control, the first version of this fix exports another layout and changes `NEXT_STRUCT_ID` |
| Migration equivalence in place on HSQLDB, with 5.17's own exports left out (first version of the fix) | the export equals the reference in all 266 files. Without the fix it has eight files more |

The checks of all types were made by hand and aren't in CI. 5.17.9 keeps the fault, so the equivalence
check still exports twice with it.

## For a port to upstream

On `fix/layout-export-keeps-profiles`, the code commits are 8d0ea63d4, b545ff0aa and
e8bb10796, to be applied in that order. On `master` at
657741e9b3:

* `RDBMUserLayoutStore` conflicts in the first commit. It needs the branch that
  skips `addUserProfile`, the layout id in `getPersonalUserLayout`, and its update of
  `NEXT_STRUCT_ID`. The surrounding JDBC code differs.
* The tests extend `RDBMDistributedLayoutStoreCharacterizationTest`, which `master` lacks. They need
  that class with its fixtures, or a home of their own.

## LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I154 | Data | The export of layouts stored a `default` profile for each user without one. | **Fixed**. Open: an export can still store one for a fragment's owner when the exported layout refers to a removed fragment (`FragmentActivator`) |
