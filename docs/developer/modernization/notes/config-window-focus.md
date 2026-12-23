# Handoff: the window with a portlet's settings

Branch `fix/config-window-focus` in uPortal and uPortal-start, from `staging/landing-29` (uPortal
`581382298`, uPortal-start `9c7513f92`). The window opens from "Configure" on a portlet in a region
and from "Manage This Skin". Its code is `modern-config-lightbox.js`, and its markup is in `regions.xsl`.

## The faults and their causes

| Fault | Cause | Fix |
| --- | --- | --- |
| The window opens without the focus | The window has no `tabindex`, so Bootstrap can't focus it | The script gives it one, and its title as its name |
| The page behind can still be used with a keyboard | The script left that page as it was | Everything outside the window is `inert` while it is open. An empty element on each side catches Tab, and Bootstrap sends it back into the window |
| The focus is lost when the window closes | The script forgets the link | It goes back to the link. When the link is hidden, it goes to the portlet around it |
| Cancel in the skin's settings does nothing | The form's own script handles it, and `innerHTML` doesn't run scripts | The window closes itself for `button[type=button].cancelButton` |

A Cancel that submits its form or follows a link worked before, and still does. Among the
portlets of the quickstart, the skin's form has the other kind. After the window was closed, the next
page had the skin's CSS and no form, so the portlet had left its settings mode.

The XSL is unchanged, so that the rendering pipeline isn't touched.

## uPortal 5.17.9

It has both faults. Its `modern-config-lightbox.js` and the markup of the window are the same as on
`staging/landing-29` before this branch (compared with the released war). Its skin form differs only in a
`role`. I haven't run 5.17.9. The change to the script can go upstream as it is.

## Found and not changed

* Nobody can reach "Configure" of a portlet in a region with a keyboard. `.hover-chrome` has
  `display: none` until the pointer is over the portlet (`regions.scss`, `regions.xsl`). 5.17.9 has the
  same markup. The spec uses the pointer to show that link.
* The settings of Google Analytics consist of a script and buttons that rely on it. In the window
  that script doesn't run, so they can't work there. This is read from the code.
* "Close" on the window's button is always in English.

## Evidence

`tests/ux/portlets/config-window.spec.ts` in uPortal-start has two tests, for the skin's settings and
for the Legal Footer, a portlet from another web application. They use the keyboard, and axe finds nothing in
the window with the skin's settings. Both failed on the build without the fix, at the missing name.
A script had shown the lost focus and the dead Cancel before. With the fix they passed 8 of 8 times. The specs of
the smoke, skin and Simple Content tests passed too (179). Local portal on JDK 21, HSQLDB, Chromium 1243.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Accessibility | The window with a portlet's settings lost the focus, and Cancel in the skin's settings did nothing. | Fixed on `fix/config-window-focus`. 5.17.9 has both faults, so the fix can go upstream. |
| MOD-I? | Accessibility | "Configure" of a portlet in a region can't be reached with a keyboard. | Open |
| MOD-I? | Portlets | The settings of Google Analytics can't work in the window, because their script doesn't run there. | Open. Read from the code. |
