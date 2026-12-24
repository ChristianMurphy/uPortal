# An export stops at a user with preferences in a portlet outside the layout

Branch `fix/export-without-request`, from `feat/uportal-6` at `0b134ad197`.

The address `/p/xkcd` opens that portlet for a user whose layout doesn't have it. The portal stores its
preferences with the layout node id `ctf.` and the number of the portlet definition.

`dataExport` stopped at such a user with "No ServletRequestAttributes or PortletRequestAttributes available".
`RDBMDistributedLayoutStore` read the entities with the DAO for transient portlets, which asks the current
request for the user's layout. The import of a layout read them the same way.

The store reads the entities as they are stored now, like `RDBMUserIdentityStore`.

* The export leaves these preferences out, with a warning in its log. The file refers to a portlet by its
  place in the layout, and these portlets have none.
* The import doesn't delete them. It deletes the preferences of every portlet that isn't in the file, and
  these can't be in it.

Both also apply to an export or import in the browser. There the export didn't stop, but the import deleted
these preferences.

A browser export could also write such a preference to another portlet of the user's file. The DAO for
transient portlets gave the entity the node id that the portlet has in the layout of the administrator who
is signed in. In a review with the real DAO, a preference of `xkcd` came out under `snappy`. The stored
node id starts with `ctf.` and matches no node of the file, so this can't happen now.

## The types after a failure

One failure used to keep all later types from being exported. `exportAllDataOfType` collects the failures of
all types now and throws at the end, with the count for each type. The log has each failure when it
happens, as before.

## Evidence

On `javax`, JDK 21 and HSQLDB: `portlet-modes.spec.ts` for `about-college-life` and `xkcd` stored the preferences.
`dataExport` then failed for both users and didn't export the types after `layout`. With the fix it exports all
14 types, the import passes and the preferences are still stored. A second export differs only in the 3
stylesheet descriptors, which is another fault.

## Proposed LOG rows

| Id | Finding |
| --- | --- |
| MOD-I? | `dataExport` stopped at a user with preferences in a portlet outside the layout, an import in the browser deleted those preferences, and an export in the browser could write them to another portlet of the user. **Fixed** in `RDBMDistributedLayoutStore`. |
| MOD-I? | When one entity fails, `JaxbPortalDataHandlerService.exportAllDataOfType` finished its type and didn't export the types after it. **Fixed:** it exports all types and throws at the end. |
