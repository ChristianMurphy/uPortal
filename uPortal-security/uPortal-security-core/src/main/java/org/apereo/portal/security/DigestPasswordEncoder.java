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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Checks the password hashes that uPortal stored up to 5.17: the Base64 form of an 8 byte salt and
 * the digest of the salt and the password, after a prefix that names the algorithm.
 */
class DigestPasswordEncoder implements PasswordEncoder {

    static final String MD5_PREFIX = "(MD5)";
    static final String SHA256_PREFIX = "(SHA256)";

    private static final int SALT_BYTES = 8;

    @Override
    public String encode(CharSequence password) {
        throw new UnsupportedOperationException("New passwords get another kind of hash");
    }

    @Override
    public boolean matches(CharSequence password, String encoded) {
        if (encoded.startsWith(MD5_PREFIX)) {
            return matches(password, encoded.substring(MD5_PREFIX.length()), "MD5", 1);
        }
        if (encoded.startsWith(SHA256_PREFIX)) {
            return matches(password, encoded.substring(SHA256_PREFIX.length()), "SHA-256", 1000);
        }
        throw new IllegalArgumentException("The stored password has an unknown format");
    }

    private static boolean matches(
            CharSequence password, String encoded, String algorithm, int iterations) {
        final byte[] stored = Base64.getMimeDecoder().decode(encoded);
        if (stored.length <= SALT_BYTES) {
            return false;
        }
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance(algorithm);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        digest.update(stored, 0, SALT_BYTES);
        byte[] hash = digest.digest(password.toString().getBytes(UTF_8));
        for (int i = 1; i < iterations; i++) {
            hash = digest.digest(hash);
        }
        return MessageDigest.isEqual(Arrays.copyOfRange(stored, SALT_BYTES, stored.length), hash);
    }
}
