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

With such a profile the store also leaves `UP_USER.NEXT_STRUCT_ID` alone. The export raised it for a
user with layout rows and no profile.

## Evidence

| Check | Result |
| --- | --- |
| Export of a user without a layout, with a layout and only another profile, and with a layout and no profile (`RDBMDistributedLayoutStoreCharacterizationTest`) | the rows of the user are the same before and after. The exported layout equals the one with a stored profile. The tests fail without the fix |
| Import of the layout of a user who had only another profile | the page is the same, apart from the numbers of the user's own nodes, which every import assigns again |
| `dataExport` of all 14 types on a database that 5.17.9 had created and filled (HSQLDB) | no row and no sequence of its 90 tables changes. As a control, the build without the fix adds eight rows to `UP_USER_PROFILE` and moves its counter |
| Migration equivalence in place on HSQLDB, with 5.17's own exports left out | the export equals the reference in all 266 files. Without the fix it has eight files more |

The check of all types was made by hand and isn't in CI. 5.17.9 keeps the fault, so the equivalence
check still exports twice with it.

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I154 (update) | Data | The export of layouts stored a `default` profile for each user without one. | **Fixed**. Exports only read |
