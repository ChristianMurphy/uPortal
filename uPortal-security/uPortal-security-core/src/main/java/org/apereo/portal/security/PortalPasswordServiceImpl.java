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
import java.util.Collections;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Hashes the passwords of local accounts with Spring Security's {@link DelegatingPasswordEncoder},
 * whose hashes start with the name of their algorithm in braces. The hashes that uPortal 5 stored
 * can still be checked.
 */
@Component("portalPasswordService")
public class PortalPasswordServiceImpl implements IPortalPasswordService {

    /** PBKDF2 takes a password of any length, where bcrypt stops at 72 bytes. */
    private static final String ALGORITHM = "pbkdf2@SpringSecurity_v5_8";

    private final DelegatingPasswordEncoder encoder;

    public PortalPasswordServiceImpl() {
        encoder =
                new DelegatingPasswordEncoder(
                        ALGORITHM,
                        Collections.singletonMap(
                                ALGORITHM, Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()));
        encoder.setDefaultPasswordEncoderForMatches(new DigestPasswordEncoder());
    }

    @Override
    public String encryptPassword(String cleartext) {
        return encoder.encode(normalize(cleartext));
    }

    @Override
    public boolean validatePassword(String cleartext, String encrypted) {
        // If local account has no password, do not allow login.
        return cleartext != null
                && encrypted != null
                && encoder.matches(normalize(cleartext), encrypted);
    }

    @Override
    public boolean isUpgradeNeeded(String encrypted) {
        return encrypted != null && encoder.upgradeEncoding(encrypted);
    }

    /** An accented letter may be typed as one character or as two. uPortal 5 did this too. */
    private static String normalize(String cleartext) {
        return Normalizer.normalize(cleartext, Normalizer.Form.NFC);
    }
}
