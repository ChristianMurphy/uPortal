# Handoff: the Configure link of a portlet in a region

Branch `fix/configure-link-keyboard` in uPortal and uPortal-start, from `staging/landing-29` (uPortal
`581382298`, uPortal-start `9c7513f92`). It is finding 1 of `config-window-focus.md`. The commits of
`fix/config-window-focus` are repeated here, because the second part changes the same script.

## The link

A portlet in a region has no title bar. Its links, such as Configure, are over its corner while the
pointer is over it (`.hover-chrome` in `regions.xsl` and `regions.scss`). They had `display: none` at
other times, and Tab doesn't stop at such a link.

The change to the link is in `regions.scss` alone:

* The links are clipped and transparent in place of `display: none`, and show under the pointer or
  with the focus. The script in `regions.xsl` still writes `display: none` into the element after the
  pointer has left. The style overrules it with `!important`.
* The link of the skin's portlet was partly above the page, and that portlet has no height, so the
  pointer couldn't show it. It is at the top of the page now.
* The icon in the footer was white on light gray. It is dark, as in the other regions.

On a phone, a tap on the portlet shows its links, as the pointer does. A tap can't show the link
of the skin's portlet. Showing the links there all the time was tried and
dropped, because that link then covers the button of the menu.

## Evidence

`tests/ux/portlets/configure-link.spec.ts` in uPortal-start uses Tab and Enter on the three portlets with such
a link in the quickstart, at the width of a desktop and of a phone. All 7 tests failed without the change,
because 200 presses of Tab didn't get to the link, and passed twice with it. The tap was tried with a script, in
Chromium's emulation of a phone. axe (10 pages) and 190 other specs passed. The layout checks passed 17 of 18 tests.
The other is "Layout at 320px, guest", which also fails here without the change. Local portal on JDK 21,
HSQLDB, Chromium 1243.

## The window that the link opens

| Fault | Cause | Fix |
| --- | --- | --- |
| On a phone, the X was off the screen | The window was at least 600 px wide (`content.scss`) | That width starts at 640 px |
| The X couldn't be seen at any width, here and in the other windows and messages with Bootstrap's X | `background: transparent` in `common.scss` took away its image | Only the color is transparent |
| The X came before the title | The markup has it first | It is at the end of the title bar, also right to left |
| The skin's settings scrolled sideways, with a spinner that never stopped | The class `hidden` is from Bootstrap 3 (`skinConfig.jsp`) | `d-none` |
| The focus was lost at closing when a script had removed the link | The script only looked around the link after the window had closed | It remembers what is around the link, and the focus goes to the portlet |
| On a dark title bar in a site's own skin, the X was hard to see | Bootstrap's image is black | The X has the color of `.modal-header` |
| In the message of the portlet manager, the X stood before the text | A typo in `alert-dismissible` (`listChannels.jsp`) | The right class |

A skin that colors only `.modal-title` has to color `.modal-header` too. A LESS skin, built on
`common.less`, gets none of the changes to the SCSS files.

All but the lost focus are older than both branches. `skinConfig.jsp` has the class `hidden` for its colors too.
The script that shows them doesn't run in the window, so I left that alone.

`config-window.spec.ts` covers these, apart from the portlet manager's message, which I looked at in a
screenshot. It opens three windows at 320 px, in both
directions. These tests failed with the X missing, and again with the old width put back. The test for the removed
link failed with the old function put back. All 6 tests passed twice with the change, and so did the 7 of
`configure-link.spec.ts`. In a run with the smoke, skin and layout specs, 239 tests passed and "Layout at
320px, guest" failed, as before.

The second test of that spec used the pointer to show the link. It uses Tab now, and the
focus returns to the link itself.

"Manage This Skin" is inside a shadow root on `staging/landing-30`. The spec follows shadow roots now. With both
branches merged into landing 30 (uPortal `f4c4524b1`, uPortal-start `18c3e78e2`), the two specs passed twice.
A wider run passed 261 tests, and axe passed 16. The one failure was "Layout at 320px, guest".

## The login form at 320 px

That failure is real, but depends on the fonts. The fields for the name and the password have no width in
the style (`loginForm.jsp`). The browser sizes them for 20 characters of its own font. Here they are 226 px
wide and end 12 px outside their column. They are still on the screen. GitHub's
runs have other fonts and pass. I haven't changed it.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Accessibility | "Configure" of a portlet in a region couldn't be reached with a keyboard. | Fixed on `fix/configure-link-keyboard`, in place of the open row in `config-window-focus.md`. The released 5.17.9 has the same markup and script. |
| MOD-I? | Accessibility | The X of windows and messages couldn't be seen, and on a phone the window with a portlet's settings was wider than the screen. | Fixed on `fix/configure-link-keyboard`. |
| MOD-I? | Layout | The login form's fields have no width of their own, and can be wider than their column at 320 px. | Open. Depends on the fonts of the device. |
