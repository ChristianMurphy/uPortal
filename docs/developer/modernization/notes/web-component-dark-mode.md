# Handoff: web components on a computer in dark mode

Branch `fix/web-component-dark-mode`, from `feat/uportal-6` at `29f02cb`. It was part of the first
admin pages branch and is on its own now, because it raises the browser versions that the web
components need.

## What was wrong

On a computer in dark mode, the web components had dark inputs on Respondr's light pages. Bootstrap
writes such colors with `light-dark()`, which follows the color scheme of the page. The build turned
it into variables that a `prefers-color-scheme` media query sets, because its CSS target included
browsers without the function.

The CSS target is now the first browsers with `light-dark()`. These are Chrome and Edge 123, Firefox
120 and Safari 17.5. `built-styles.unit.test.ts` fails without it.

## Which browsers uPortal promised before

`docs/SUPPORTED_BROWSERS.md` promises the latest release of Chrome, Edge, Firefox and Safari and the
one before it. In December 2026 these are Chrome 159 and 158, Firefox 162 and 161, and Safari 27.3 and
its predecessor. Firefox's current ESR, 153, is newer than the new target too. The document doesn't
promise older versions.

It still lists Internet Explorer, which can't run the web components or Bootstrap 5. Whether to take
it out for 6.0 is the owner's choice.

The versions come from `@mdn/browser-compat-data` 8.1.14.

## Not checked

The fix was seen in Chromium. Nobody has looked at Firefox or Safari.

## Proposed LOG row

| ID | Area | Issue | Status |
| --- | --- | --- | --- |
| MOD-I580 | Web components | On a computer in dark mode, the web components had dark inputs on Respondr's light pages, such as the search box. The build turned Bootstrap's `light-dark()` into variables that follow the system's setting. | **Fixed** ("fix(webcomponents): follow the page's color scheme, not the system's"): the CSS target is the first browsers with `light-dark()`. |
