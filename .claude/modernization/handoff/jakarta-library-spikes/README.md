# Handoff: jakarta-library-spikes

These patches are for uPortal (not uPortal-start). They replace commit `d4441d5` on
`docs/jakarta-library-spikes`. Apply them with `git am` on `origin/feat/uportal-6` (`f3c9d78`)
in place of `d4441d5`, then add the note commits on top.

After the reviewer's points, the tree after the three patches differs from `d4441d5` in four
places, and `git diff d4441d5` on the result shows only these:

* each copied class has a Javadoc line saying it is a copy of person-directory 1.8.16
* a test covers `clearExistingAttributes`
* the filter builds its debug message only when debug logging is on
* UPGRADING-6.0 has a section on the new class and logger names

Keep the three together at landing. The first patch alone passes its tests and fails
`spotbugsMain` with six findings in the copied code (three null puts into a `ConcurrentHashMap`
and three log calls with request values). The second and third patches fix them.
