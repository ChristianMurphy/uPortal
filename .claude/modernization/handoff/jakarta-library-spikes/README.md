# Handoff: jakarta-library-spikes

These patches are for uPortal (not uPortal-start). They replace commit `d4441d5` on
`docs/jakarta-library-spikes`: apply them with `git am` on `f3c9d78` in place of `d4441d5`, then
add the note commit on top. The tree after the three patches is the same as after `d4441d5`.

Keep the three together at landing. The first patch alone passes its tests and fails
`spotbugsMain` with six findings in the copied code (three null puts into a `ConcurrentHashMap`
and three log calls with request values). The second and third patches fix them.
