# Portlet parameters without a value

`IPortletDefinitionParameter.getValue` can return null. Most callers accept that. These didn't:

* `RDBMDistributedLayoutStore.saveStructure`, for a portlet on the layout. The save can happen at sign-in,
  when the merge with the fragments changed the user's layout. That sign-in got error 500.
* `DistributedLayoutManager.updateChannelNode`, in two places, when the user overrides the parameter on
  a portlet of their own or of a fragment.
* `ChannelListController`, for `iconUrl`. Both portlet lists failed as a whole.

The layout code now treats null as an empty string. It is what the layout document has for such a
parameter anyway. The portlet lists leave the icon out.

The other callers in the Java code were read, and they accept null or only pass it on. In
`PortletMaintenanceScheduler`, a date without a value is logged as an error and ignored.

## How such a parameter gets into the database

* **An import**, by file or through `/api/import`. The schema has `value` as optional.
* **Portlet Administration** leaves out blank parameters, but stores the maintenance dates and times as
  they are, even if they are empty. Oracle stores an empty string as null, so there they come back
  without a value. This comes from reading the code. It wasn't tested on Oracle.
* On Oracle, the import of an empty `<value/>` should end the same way, for the same reason.

## Evidence

| Check | 5.17.9 | 6.0 without the fix | With the fix |
| --- | --- | --- | --- |
| Sign-in of `fixture-zoe`, whose layout has `fixture-rich-content` with a parameter without a value | error 500 | error 500 | her tabs |
| Both portlet lists, after the `iconUrl` of `calendar` was set to null | error 500 | error 500 | 200 |
| `fixture-rich-content` and `calendar` opened by their address | not tried | 200 | 200 |

All of this ran on HSQLDB. Each of the four places has a test that fails without its fix.

## Also seen

A value stored for a parameter of a user's own portlet is never read, because the per-parameter override
flag was removed in 2010 (a51ff9fa9a, UP-2656). No page of uPortal sets one. This won't be fixed. Storing
these values could stop later.

## Proposed LOG rows

| ID | Area | Finding | State |
| --- | --- | --- | --- |
| MOD-I? | Layout | A portlet parameter without a value made the save of a layout and the portlet lists fail. | **Fixed** |
| MOD-I? | Layout | A value stored for a parameter of a user's own portlet is never read. No page of uPortal sets one. | Won't fix. Storing these values could stop later |
