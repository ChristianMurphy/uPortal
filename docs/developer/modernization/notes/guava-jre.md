# Guava 33.8.0-jre

Branch `build/guava-jre`, from `staging/landing-38`. It replaces Guava 32.0.0-android.

## Reason

On JDK 24 and later the JVM warns when a class uses the memory methods of `sun.misc.Unsafe`, and a later JDK
removes them (JEP 471 and JEP 498). In uPortal's own web application the warning came from Guava.

## What was measured

A small program on JDK 25 with `--sun-misc-unsafe-memory-access=debug`, which reports each use. It calls Guava's
futures, a cache with statistics, `UnsignedBytes.lexicographicalComparator` and `Hashing.farmHashFingerprint64`:

| Version | Uses `Unsafe` in |
| --- | --- |
| 32.0.0-android, 32.1.3-android, 33.0.0-android, 33.4.0-android | all four |
| 33.6.0-android, 33.8.0-android | the cache, the comparator and the hash |
| 33.4.5-jre, 33.4.8-jre, 33.8.0-jre | none |

33.8.0 was the newest release on 2026-12-24. Its classes are for Java 8. No reason for the `-android` variant
is in the build or in the notes.

## The web application

`jsr305` and `checker-qual` came with the old Guava only, and are gone from the WAR. uPortal's code uses
neither. `failureaccess` goes from 1.0.1 to 1.0.3, `error_prone_annotations` from 2.50.0 to 2.52.0 and
`j2objc-annotations` from 2.8 to 3.1.

Portlet WARs bring their own Guava, and this doesn't change it.

## What is left

`classgraph` 4.8.173 in resource-server 1.0.48 uses `Unsafe` too. 4.8.179 still does, and 4.8.180 and 4.8.201
don't. `webjars-locator-core` 0.59 asks for 4.8.173, so it needs a release of resource-server. classgraph 6.0.4
has classes for Java 25 and doesn't run on 21.

Other libraries of the web application have `Unsafe` in their classes: AspectJ, Byte Buddy, Netty and
Spring. I searched the class files for the name and didn't run those classes. With `Unsafe` denied, the portal starts on JDK 25 and
users can sign in.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I? | Guava 32.0.0-android uses `sun.misc.Unsafe`, which JDK 24 and later warn about. **Fixed** with 33.8.0-jre. |
| MOD-I? | classgraph 4.8.173 in resource-server 1.0.48 uses `Unsafe::invokeCleaner`, so JDK 24 and later print a warning at Tomcat's start. Version 4.8.180 doesn't use it. **Open** until a resource-server with it is released. |
