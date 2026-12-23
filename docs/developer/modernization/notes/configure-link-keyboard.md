# Handoff: the Configure link of a portlet in a region

Branch `fix/configure-link-keyboard` in uPortal and uPortal-start, from `staging/landing-29` (uPortal
`581382298`, uPortal-start `9c7513f92`). It is finding 1 of `config-window-focus.md`, on the branch
`fix/config-window-focus`.

A portlet in a region has no title bar. Its links, such as Configure, are over its corner while the
pointer is over it (`.hover-chrome` in `regions.xsl` and `regions.scss`). They had `display: none` at
other times, and Tab doesn't stop at such a link.

The change is in `regions.scss` alone:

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

## With fix/config-window-focus

Both branches merge without a conflict, and a build of the two passed both specs after one change. The
second test of `config-window.spec.ts` expects the link to be hidden without the pointer. With this
branch it can reach the link with Tab, and the focus returns to the link itself.

## Proposed LOG rows

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I? | Accessibility | "Configure" of a portlet in a region couldn't be reached with a keyboard. | Fixed on `fix/configure-link-keyboard`, in place of the open row in `config-window-focus.md`. The released 5.17.9 has the same markup and script. |
