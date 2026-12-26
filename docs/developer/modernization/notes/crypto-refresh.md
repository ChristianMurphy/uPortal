<!-- markdownlint-disable -->

# Current cryptography settings

Branch `feat/crypto-refresh` in uPortal and uPortal-start, from the integration branches at
`6a0b416977` and `a570f5e5b`. Facts from outside were looked up on 2026-12-26.

## 1. Password hashes

6.0 writes `{pbkdf2-sha256-600000}`, then a salt of 16 bytes and 32 bytes of PBKDF2 with
HMAC-SHA-256, in hexadecimal. It reads this, `(SHA256)` and `(MD5)`. 5.17 writes `(SHA256)` and reads
`(SHA256)` and `(MD5)`.

* **The cost.** The [OWASP Password Storage Cheat
  Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) advises
  600,000 iterations for PBKDF2 with HMAC-SHA-256. So the default stays.
* **The setting.** `org.apereo.portal.security.passwordHash.iterations`, from 600,000 to 10,000,000.
  A lower number than OWASP's isn't useful, and the highest one takes several seconds.
* **Any count is read.** The count is in the name of the hash. A sign-in replaces a hash with fewer
  iterations than the setting, and keeps one with more.
* **The time of a refused sign-in** is that of one new hash, also for a stored hash with fewer
  iterations. The password service now does this itself.

### 5.17

A site can go back from 6.0 to 5.17 without new passwords if 5.17 reads the new hash. The patch is
prepared on local branches and isn't pushed. It adds a third format to
`PortalPasswordServiceImpl.validatePassword`, with the JDK's `PBKDF2WithHmacSHA256`, for any count up to
10,000,000. 5.17 still writes `(SHA256)`. The CAS server of uPortal-start 5
(`PersonDirAuthenticationHandler`) gets the same. The tests use hashes that 6.0 made, with 600,000 and
700,000 iterations, an empty password, and one with an accent in both forms. They fail without the
patch.

## 2. Tokens for soffits

They had jasypt's format: DES with a key from one password and 1000 rounds of MD5. Now
`AesTextEncryptor` makes a JWE with jjwt, which uPortal already uses to sign the tokens.

* **A256KW and A256GCM.** Each token has a random key of its own, wrapped with the key from the
  password. SP 800-38D allows 2^32 random IVs for one key. With a key for each token
  the limit doesn't matter. One key for all tokens could pass it on a large portal.
* **The key** is PBKDF2 with HMAC-SHA-512 and 220,000 iterations, OWASP's number. It is made once, at
  the start. The salt is fixed, because the portal and the soffit have to make the same key without
  an exchange. It has the purpose in it.
* **Time.** Encrypting and decrypting a token of 3000 characters takes about 0.1 ms, and took 0.3 ms
  (5000 rounds on JDK 21). The key takes 0.2 to 0.7 s at the start. A token of 3000 characters goes from
  4024 to 4139.
* **The new format is the default.** Soffits with an older `uPortal-soffit-renderer` can't read it, so
  UPGRADING tells sites to rebuild them first or to set
  `org.apereo.portal.soffit.jwt.encryptionFormat=uportal5`. Both sides read both formats.

`AesTextEncryptorTest` checks the key against one that OpenSSL made.

## 3. Redis, Valkey and mail over TLS

* **Redis.** The settings are in the README of `uPortal-session`. PEM files, as Redis and Kubernetes
  have them. The host name is always checked. `RedisTlsTest` has a small TLS server in the JVM: it
  refuses a certificate that isn't trusted or is for another host, and sends the portal's own. With
  the check of the host name left out on purpose, the test of the other host failed.
* **Mail.** `PortalMailSender` adds STARTTLS, a user name and a password. `MailServerTlsTest` uses
  GreenMail.
* **Not a setting:** a password for Sentinel itself, and a CA file for mail. The mail server's
  certificate has to be one that the JVM trusts.
