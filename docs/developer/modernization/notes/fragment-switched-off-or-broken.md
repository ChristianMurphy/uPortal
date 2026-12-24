# Save and change layouts while a fragment is switched off or broken

Branch `fix/fragment-switched-off`, on `fix/keep-layout-of-missing-person`. Both faults were found there by
reading (`keep-changes-to-hidden-fragments.md`).

## The owner of a fragment without an audience (MOD-I762)

An administrator can switch a fragment off by giving it no audience. Its owner then prepares the new content,
and the administrator switches it on again. After each save of an owner, `updateCachedLayout` loads the
fragment again. Without an audience there is no view, and it threw an `IllegalStateException`.

* **A change on the page** was stored first, in a transaction of its own. Then the answer was an error, so the
  owner was told that the change wasn't saved.
* **An import of the owner's layout** runs in one transaction. It failed, and nothing was stored.

Now both go through, and the content is there when the fragment has an audience again. The method also
made a copy of the layout and set an id in it. Nothing used the copy, so it is gone. The first load
stays: it registers the locale, and without that the other servers wouldn't drop their copy of the fragment.

## Changes while another fragment can't be loaded (MOD-I763)

`getFragmentNodeInfo` looks for a node in the views of all fragments, in their order. If one failed to load,
so did the call. It is called for these changes to a fragment's node:

* a new name for a tab (`updateNodeAttribute`), by any user
* new parameters of a portlet (`updateChannelNode`)

So one broken fragment, also one for other users, kept everybody from renaming a tab of a fragment that
comes after it. Tabs that the store had looked up before were in its cache and still worked. Reading the
page doesn't call it.

Now the store goes on to the other fragments. If none of them has the node, the change still fails. The
broken fragment may have the node and forbid the change, and the callers take "not found" for a node
without restrictions. The log gets one warning for each broken fragment.

## 5.17.9

By reading only, it has both faults. Its `updateCachedLayout` is the same, and its `getFragmentNodeInfo` has the
same loop without a catch. There a fragment whose owner's layout can't be read also ends that loop, with a
null pointer.

## Evidence

`RDBMDistributedLayoutStoreCharacterizationTest`: `theOwnerOfAFragmentWithoutAnAudienceCanSaveTheLayout`,
`theLayoutOfAFragmentWithoutAnAudienceCanBeImported` and
`aTabCanBeRenamedWhileAFragmentForOthersCannotBeLoaded`. Each failed before the fix. The last one also
checks that a rename fails if the tab's own fragment can't be loaded. Not run on a portal, or with several
servers.
