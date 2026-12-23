# The portal runs on JDK 21 (P4-2)

Branch `build/portal-on-jdk-21` in uPortal and uPortal-start. The module opens came earlier
(uPortal-start `notes/jdk21-opens.md`, MOD-I365 to MOD-I369). This branch makes JDK 21 the portal's
JDK.

## The bytecode level

ADR 0002 and ADR 0003 put it at this step:

* ADR 0003, line 69: "The bytecode level rises later, with the runtime JDK (ADR 0002)."
* ADR 0002, line 89: "The runtime JDK goes from 11 to 21 at P4 and to 25 by P6."
* ADR 0003, line 81: "source code stays at the Java 11 language level until the runtime moves".

The rise to 21 is one commit in uPortal, `build!: compile for java 21`. uPortal-start doesn't
depend on it: its JDK 21 also runs classes compiled for Java 11. Leaving the commit out of a
landing leaves the runtime change whole, except for the UPGRADING-6.0 section, which is in the
same commit.
