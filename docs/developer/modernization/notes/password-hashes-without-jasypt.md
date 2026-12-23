<!-- markdownlint-disable -->

# Password hashes and encrypted texts without jasypt (P5-4)

Branch `refactor/password-hashes-without-jasypt` in uPortal, from the integration branch at
`29f02cbd4a`.

## Fixtures first

`jasypt-passwords.properties` (uPortal-security-core) and `jasypt-texts.properties`
(uPortal-soffit-core) have values that jasypt 1.9.3 made on JDK 11, configured as uPortal 5.17
configures it. The passwords, keys and texts are made up. Some are empty,
fill one cipher block exactly, or have 100 characters. Others have accented letters (as one
character and as two), Chinese, or a character outside the Basic Multilingual Plane. For the encryptor there are also triple DES with
5000 iterations and the AES example from `securityContext.xml` with BouncyCastle.

The first commit adds only the hashes and a test that reads them, and that test passes with jasypt.

## The formats

* **Password hash.** `(MD5)` or `(SHA256)`, then the Base64 form of an 8 byte salt and the digest.
  The digest is of the salt and the password's UTF-8 bytes in normal form C, once for MD5. For
  SHA-256 the result is hashed 999 times more.
* **Encrypted text.** The Base64 form of the salt and the encrypted UTF-8 bytes. The salt is as
  long as the cipher's block. The default is `PBEWithMD5AndDES` with 1000 iterations.
* **Property value.** `ENC(` and `)` around such a text.

## What replaces jasypt

* `PortalPasswordServiceImpl` uses `DelegatingPasswordEncoder`, as LOG plans it. New hashes are
  PBKDF2 with 600,000 iterations of HMAC-SHA-256 and a 16 byte salt. OWASP advises this count.
  `DigestPasswordEncoder` checks the old hashes.
* `SimpleSecurityContext` stores a new hash after a sign-in with an old one. One statement compares
  the old hash and stores the new one, so a password that changed in the meantime isn't touched.
  If it fails, the sign-in succeeds and the next one tries again.
* `PasswordBasedTextEncryptor` (uPortal-soffit-core) reads and writes jasypt's text format with the
  JDK's cipher classes. `JwtEncryptor`, `PasswordBasedStringEncryptionService` (cached passwords)
  and `EncryptedProperties` use it.

## Choices

* **PBKDF2, not bcrypt.** bcrypt uses only the first 72 bytes of a password, which is 24 Chinese
  characters. The old hashes had no limit. PBKDF2 needs no further library.
* **The column.** `UP_PERSON_DIR.ENCRPTD_PSWD` is a `VARCHAR(256)` for all vendors in the frozen
  5.17 schema (uPortal-start `tests/db/snapshots/5.17`). A new hash has 118 characters.
* **An id of our own, `pbkdf2-sha256-600000`.** Spring Security's id for its 5.8 defaults means
  310,000 iterations. With the count in the id, a later release can raise it with an
  encoder under a new id. This one stays for the stored hashes, which a sign-in then replaces.
* **One setting, `org.apereo.portal.security.passwordHash`.** The CAS 3.6 server of uPortal-start 5
  reads the hashes from the portal's database and knows only the old ones. With `sha256` the portal
  replaces no hash and makes new ones as uPortal 5 did. A switch for the upgrade alone would still
  lock out each user who changes the password. uPortal-start 6 has no `overlays/cas`, and its
  development CAS server has its own list of users, so nothing had to change there.
* **The soffit format stays.** A soffit application is built with its own version of
  `uPortal-soffit-renderer` and decrypts the tokens itself, so a change on the portal's side alone
  would break it.
* **Every sign-in costs one slow hash**, whether the account exists or not, so the time of the
  answer doesn't depend on the kind of hash.
* **The entity's version doesn't change** when a sign-in replaces a hash. Otherwise an
  administrator who has the account open couldn't save the form.
* **Settings of jasypt without a replacement stop the start.** Spring names a property that a bean
  doesn't have. `stringOutputType` has a setter only to refuse anything but `base64`.
* `UP_JASYPT_KEY` keeps its name, because sites set it.

## Evidence

* `StoredPasswordHashesTest` of the first commit: 4 of 4 pass with jasypt 1.9.3 itself, run by hand
  with JUnit on JDK 11.
* uPortal CI run 51225574332 passes with the code of this branch, on JDK 21 and 25. It runs every
  module's tests and SpotBugs.
* The first version, with 310,000 iterations: uPortal-start Integration 51231495828 and uPortal DB
  integration 51232700524 pass. HTTP replay 51231499026 compared 2387 requests with 5.17 and found
  one new difference. The export of a user who has signed in has the new hash. That is intended,
  and the branch in uPortal-start masks the salt and registers it.
* The runs with 600,000 iterations are in the report of this topic.
* Not checked: the upgrade at sign-in in a cluster, and an encrypted property in a running portal.

A local program let jasypt 1.9.3 and `PasswordBasedTextEncryptor` read each other's output for 500
texts of 0 to 499 random characters. Every text came back unchanged, in both directions.

## What is left

* uPortal-start's `gradle/tasks/perf.gradle` still makes its test accounts with jasypt. The portal
  reads those hashes.
* Accounts whose owners don't sign in keep an old hash.
* The `sha256` setting is for the move of CAS. A later major release can remove it.

## Program that made the fixtures

Run with `java -cp jasypt-1.9.3.jar:bcprov-jdk15on-1.70.jar:commons-codec-1.11.jar Fix.java`.

```java
import java.util.*; import java.io.*; import java.nio.charset.StandardCharsets;
import org.jasypt.digest.config.SimpleDigesterConfig; import org.jasypt.util.password.ConfigurablePasswordEncryptor;
import org.jasypt.util.text.BasicTextEncryptor; import org.jasypt.encryption.pbe.StandardPBEStringEncryptor;
public class Fix {
 static String esc(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray()){if(c=='\\')b.append("\\\\");else if(c<32||c>126)b.append(String.format("\\u%04X",(int)c));else if(c==' '&&b.length()==0)b.append("\\ ");else b.append(c);}return b.toString();}
 static ConfigurablePasswordEncryptor enc(String alg,int it){ConfigurablePasswordEncryptor e=new ConfigurablePasswordEncryptor();SimpleDigesterConfig c=new SimpleDigesterConfig();c.setIterations(it);c.setAlgorithm(alg);c.setSaltSizeBytes(8);e.setConfig(c);return e;}
 public static void main(String[] a)throws Exception{
  String[][] t={{"ascii","correct horse battery staple"},{"empty",""},{"accented","Zo\u00eb \u00d1and\u00fa"},{"decomposed","Zoe\u0308 N\u0303andu\u0301"},{"unicode","\u674e\u5c0f\u9f8d \ud83d\ude00"},{"long",String.join("",Collections.nCopies(10,"0123456789"))}};
  ConfigurablePasswordEncryptor md5=enc("MD5",1),sha=enc("SHA-256",1000);
  try(PrintWriter w=new PrintWriter("passwords.properties","ISO-8859-1")){
   w.println("# Made with jasypt 1.9.3, configured as uPortal 5.17 configured it. The passwords are made up.");
   for(String[] x:t){w.println(x[0]+".password="+esc(x[1]));w.println(x[0]+".md5=(MD5)"+md5.encryptPassword(x[1]));w.println(x[0]+".sha256=(SHA256)"+sha.encryptPassword(x[1]));}}
  String[][] keys={{"plain","CHANGEME"},{"accented","cl\u00e9 secr\u00e8te"},{"decomposed","cle\u0301"}};
  try(PrintWriter w=new PrintWriter("texts.properties","ISO-8859-1")){
   w.println("# Made with jasypt 1.9.3. The keys and texts are made up.");
   t=new String[][]{{"short","secret"},{"empty",""},{"block","12345678"},{"unicode","Zo\u00eb \u674e\u5c0f\u9f8d \ud83d\ude00"},{"jwt","eyJhbGciOiJIUzUxMiJ9.eyJzdWIiOiJzdHVkZW50In0.bm90LWEtcmVhbC1zaWduYXR1cmU"}};
   for(String[] x:t)w.println("text."+x[0]+"="+esc(x[1]));
   for(String[] k:keys){w.println("key."+k[0]+"="+esc(k[1]));
    if(!k[0].equals("plain")){StandardPBEStringEncryptor s=new StandardPBEStringEncryptor();s.setAlgorithm("PBEWITHSHA256AND128BITAES-CBC-BC");s.setProvider((java.security.Provider)Class.forName("org.bouncycastle.jce.provider.BouncyCastleProvider").newInstance());s.setPassword(k[1]);w.println("aes."+k[0]+".short="+s.encrypt("secret"));continue;}
    StandardPBEStringEncryptor s=new StandardPBEStringEncryptor();
    try{s.setPassword(k[1]);BasicTextEncryptor b=new BasicTextEncryptor();b.setPassword(k[1]);
    for(String[] x:t){w.println("standard."+k[0]+"."+x[0]+"="+s.encrypt(x[1]));w.println("basic."+k[0]+"."+x[0]+"="+b.encrypt(x[1]));}}catch(Exception e){w.println("# "+k[0]+" refused "+e);System.out.println(k[0]+" "+e+" "+e.getCause());}
   }
   StandardPBEStringEncryptor s=new StandardPBEStringEncryptor();s.setAlgorithm("PBEWITHSHA256AND128BITAES-CBC-BC");s.setProvider((java.security.Provider)Class.forName("org.bouncycastle.jce.provider.BouncyCastleProvider").newInstance());s.setPassword("CHANGEME");
   for(String[] x:t)w.println("aes.plain."+x[0]+"="+s.encrypt(x[1]));
   s=new StandardPBEStringEncryptor();s.setAlgorithm("PBEWithMD5AndTripleDES");s.setKeyObtentionIterations(5000);s.setPassword("CHANGEME");
   for(String[] x:t)w.println("tripledes.plain."+x[0]+"="+s.encrypt(x[1]));
  }
 }}
```

## Proposed rows

* P5-4 is **done**: jasypt is gone from uPortal, new passwords get PBKDF2 hashes, and a sign-in
  replaces an old hash (`notes/password-hashes-without-jasypt.md`).
* MOD-I618 (Build): uPortal-start's `perf.gradle` still uses jasypt 1.9.3 for its test accounts. A
  few lines with the JDK's `MessageDigest` would do.
