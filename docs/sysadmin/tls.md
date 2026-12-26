# Encrypted connections (TLS)

This page says which TLS a portal has with each Java, and what to set for browsers and for the systems that the
portal connects to. The facts are from the documentation of December 2026, and we checked those about Java and
Tomcat with Java 21.0.13, Java 25.0.5 and Tomcat 11.0.30.

In most cases the defaults are right. Keep Java up to date: most changes to TLS come with its updates.

## TLS in Java 21 and 25

Java makes the TLS connections of Tomcat and of the portal.

| | Java 21.0.13 | Java 25.0.5 |
| --- | --- | --- |
| TLS 1.3 and 1.2 | on | on |
| TLS 1.1 and 1.0 | off | off |
| Key exchange X25519MLKEM768 | not available | on, and preferred |

**X25519MLKEM768** joins the usual key exchange with ML-KEM, which a future quantum computer isn't expected to
break. Somebody who records the traffic today can't read it then. It needs TLS 1.3, and the other side has to
support it too. Otherwise both use the usual key exchange, so it doesn't lock anybody out. Current browsers
offer it.

* Java 25 has had it since [25.0.5](https://www.oracle.com/java/technologies/javase/25-0-5-relnotes.html) of
  October 2026. A Java 25 before that doesn't.
* Java 21 doesn't have it. [Oracle's roadmap](https://www.java.com/en/jre-jdk-cryptoroadmap.html) plans it for
  January 2027.
* It protects the key exchange. The certificates are signed with RSA or ECDSA as before.

If you want it now, run the portal on Java 25.0.5 or later, or put a proxy that has it in front of Tomcat. With a
proxy, the browsers' connections end there, so the TLS of the proxy is the one that counts.

NIST wants RSA and elliptic curves without such an addition to be deprecated after 2030 and gone after 2035
([IR 8547](https://csrc.nist.gov/pubs/ir/8547/final)). If you have to follow CNSA 2.0, read NSA's own document. The
group that Java turns on has ML-KEM-768. Java 25.0.5 also has SecP384r1MLKEM1024, with the largest ML-KEM, and
uses it only if you put it in the list below.

### Change the groups

You don't need this for the table above. The system property `jdk.tls.namedGroups` replaces Java's list, for Tomcat
and for all outgoing connections. If your `setenv.sh` already has it, a list without `X25519MLKEM768` turns it off:

```bash
CATALINA_OPTS="$CATALINA_OPTS -Djdk.tls.namedGroups=X25519MLKEM768,x25519,secp256r1,secp384r1"
```

## Browsers to Tomcat

uPortal-start's Tomcat listens on plain HTTP. Encrypt the browsers' connections on a proxy, or on a connector of
Tomcat 11:

```xml
<Connector port="8443" protocol="org.apache.coyote.http11.Http11NioProtocol"
           SSLEnabled="true" scheme="https" secure="true" maxParameterCount="10000">
  <SSLHostConfig protocols="TLSv1.2+TLSv1.3">
    <Certificate certificateKeystoreFile="conf/portal.p12" certificateKeystorePassword="..." />
  </SSLHostConfig>
</Connector>
```

* `protocols` may be left out, because Java refuses the old versions. It is a second lock.
* `ciphers` and `cipherSuites` have good defaults. Leave them out.
* `groups` may be left out. Tomcat then takes Java's list. If you set it, separate the names with commas and write
  them as Java does: `x25519` in lower case, but `X25519MLKEM768` in capitals. Tomcat ignores a name that it
  doesn't know, and writes `Unknown TLS group` to its log.
* A Tomcat with OpenSSL 3.5 or later, through Tomcat Native or on Java 25 through Java's own access to libraries,
  has X25519MLKEM768 from OpenSSL. See
  [Tomcat's guide](https://tomcat.apache.org/tomcat-11.0-doc/ssl-howto.html). We didn't test this.

Then set the addresses and cookies as in the
[guide for a secure setup](../audit/secure-setup.md#https-and-cookies).

Check which group a browser would get, with OpenSSL 3.5 or later:

```console
$ openssl s_client -connect portal.example.edu:443 -groups X25519MLKEM768 < /dev/null | grep "Negotiated"
```

## The portal to other systems

The portal checks the certificate of the other side, and its name, with the settings below. The JVM's trust store
decides which certificates are trusted. To add your own authority, see
[TLS troubleshooting](https://github.com/uPortal-Project/uPortal-start/blob/master/docs/tls-troubleshooting.md) in
uPortal-start.

| Connection | What to set | Who does the TLS |
| --- | --- | --- |
| CAS | `cas.protocol=https`. The portal then checks tickets over HTTPS | Java |
| LDAP | `ldaps://` in `ldap.defaultLdapContext.url`. The portal has no setting for StartTLS | Java |
| Mail | `org.apereo.portal.email.starttls=true`, or `org.apereo.portal.email.protocol=smtps` | Java |
| Redis or Valkey | `org.apereo.portal.session.redis.tls.enabled=true`, see the README of `uPortal-session` | Java |
| Soffits, feeds and other web services | An address with `https` | Java |
| Database | The options of its JDBC driver, see below | the driver, mostly with Java |

Don't turn off the check of names for LDAP (`com.sun.jndi.ldap.object.disableEndpointIdentification`).

### Databases

Several drivers use TLS by default if the server offers it, but don't check the certificate. Set it yourself in
`hibernate.connection.url`:

| Database | Option |
| --- | --- |
| [PostgreSQL](https://jdbc.postgresql.org/documentation/use/) | `sslmode=verify-full`. The driver reads trusted certificates from `~/.postgresql/root.crt` or from `sslrootcert`. To use the JVM's trust store, add `sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory` |
| [MariaDB](https://mariadb.com/docs/connectors/mariadb-connector-j/using-tls-ssl-with-mariadb-java-connector) | `sslMode=verify-full` |
| [MySQL](https://dev.mysql.com/doc/connector-j/en/connector-j-connp-props-security.html) | `sslMode=VERIFY_IDENTITY` |
| [SQL Server](https://learn.microsoft.com/en-us/sql/connect/jdbc/understanding-ssl-support) | `encrypt=true;trustServerCertificate=false` |
| [Oracle](https://docs.oracle.com/en/database/oracle/oracle-database/26/jjdbc/client-side-security.html) | A `tcps` address, with `SSL_SERVER_DN_MATCH=ON` |

We didn't test these options with the portal.

## Outside of the portal

* The TLS of a proxy, of the database server and of the other systems. Both sides have to support
  X25519MLKEM768 for a connection to use it.
* The connections of portlets with settings of their own.
* The traffic between the servers of a cluster (JGroups). It has settings of its own. Keep it on a private
  network.
