/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.security;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm;
import org.springframework.stereotype.Component;

/**
 * Hashes the passwords of local accounts with Spring Security's {@link DelegatingPasswordEncoder},
 * whose hashes start with the name of their algorithm in braces. The hashes that uPortal 5 stored
 * can still be checked.
 */
@Component("portalPasswordService")
public class PortalPasswordServiceImpl implements IPortalPasswordService {

    /** Which hash a password gets: {@code pbkdf2}, or {@code sha256} as in uPortal 5. */
    public static final String PASSWORD_HASH_PROPERTY = "org.apereo.portal.security.passwordHash";

    private static final Logger logger = LoggerFactory.getLogger(PortalPasswordServiceImpl.class);

    private static final int ITERATIONS = 600_000;
    private static final int SALT_BYTES = 16;

    /**
     * The name in front of a new hash. It has everything that is needed to check the hash. To raise
     * the number of iterations, encode under a new name and keep this one for the stored hashes.
     *
     * <p>PBKDF2 takes a password of any length, where bcrypt stops at 72 bytes.
     */
    private static final String PBKDF2 = "pbkdf2-sha256-" + ITERATIONS;

    private final PasswordEncoder uPortal5Encoder = new DigestPasswordEncoder();
    private final DelegatingPasswordEncoder encoder;
    private final Format format;

    /** Makes new hashes with PBKDF2. */
    public PortalPasswordServiceImpl() {
        this(Format.PBKDF2.name());
    }

    /**
     * With {@code sha256}, new and changed passwords get the hash of uPortal 5, and a sign-in
     * replaces no hash. Another program that reads the hashes from the database may need this.
     */
    @Autowired
    public PortalPasswordServiceImpl(
            @Value("${" + PASSWORD_HASH_PROPERTY + ":pbkdf2}") String format) {
        this.format = Format.of(format);
        if (this.format == Format.SHA256) {
            logger.warn(
                    "{} is sha256. Passwords get the weaker hash of uPortal 5.",
                    PASSWORD_HASH_PROPERTY);
        }
        final Map<String, PasswordEncoder> encoders = new HashMap<>();
        encoders.put(
                PBKDF2,
                new Pbkdf2PasswordEncoder(
                        "",
                        SALT_BYTES,
                        ITERATIONS,
                        SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256));
        encoder = new DelegatingPasswordEncoder(PBKDF2, encoders);
        encoder.setDefaultPasswordEncoderForMatches(uPortal5Encoder);
    }

    @Override
    public String encryptPassword(String cleartext) {
        return (format == Format.SHA256 ? uPortal5Encoder : encoder).encode(normalize(cleartext));
    }

    @Override
    public boolean validatePassword(String cleartext, String encrypted) {
        // If local account has no password, do not allow login. An empty password never matches,
        // whatever the hash. Spring Security 7 has the same rule.
        return cleartext != null
                && !cleartext.isEmpty()
                && encrypted != null
                && encoder.matches(normalize(cleartext), encrypted);
    }

    @Override
    public boolean isUpgradeNeeded(String encrypted) {
        return format == Format.PBKDF2 && encrypted != null && encoder.upgradeEncoding(encrypted);
    }

    private enum Format {
        PBKDF2,
        SHA256;

        static Format of(String value) {
            for (Format format : values()) {
                if (format.name().equalsIgnoreCase(value.trim())) {
                    return format;
                }
            }
            throw new IllegalArgumentException(
                    PASSWORD_HASH_PROPERTY + " must be pbkdf2 or sha256, but is " + value);
        }
    }

    /** An accented letter may be typed as one character or as two. uPortal 5 did this too. */
    private static String normalize(String cleartext) {
        return Normalizer.normalize(cleartext, Normalizer.Form.NFC);
    }
}
