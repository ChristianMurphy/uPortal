# Imported profiles of users without a layout

`import-profile_v3-2.crn` inserts each new profile with the layout id 1, since b87543b499 (2009-05-07,
3.2). A user without a layout has no row 1 in `UP_USER_LAYOUT`. The sign-in then failed with "No
INIT_STRUCT_ID in UP_USER_LAYOUT" and error 500. This was seen on the 6.0 build. The import script and the
query are the same on `master`.

## The fix

`RDBMUserLayoutStore.getLayoutID` gives 0 when the user has no such layout. The user then reads the
system's layout, as at a first sign-in, and the first save stores a layout. It is one query as before,
with a join. Rows that are stored already work too, so sites don't have to repair them.

An export looks up layouts with a read-only profile, whose layout id doesn't come from that query. It
makes the same check. Without it, the export of a subscriber failed when a fragment's owner had an
imported profile and no layout.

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

`RDBMDistributedLayoutStoreCharacterizationTest` has a test of the first sign-in and save, which fails
without the fix, and one of a layout that is imported after another profile.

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
| MOD-I? | Data | After the import of a profile file, a user without a layout got error 500 at sign-in. | **Fixed**. A layout id without a layout counts as none |
| MOD-I? | Layout | A portlet parameter without a value makes the save of a layout with that portlet fail, and with it the sign-in. | Open |
| MOD-I? | Data | An exported layout lacks the style preferences of every profile but `default`. | Open. The file needs a profile name on its attribute elements |
