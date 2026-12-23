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
package org.apereo.portal.soffit.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.Properties;
import org.junit.Before;
import org.junit.Test;

/**
 * The format of an encrypted token. Soffit applications read it with the version of
 * uPortal-soffit-renderer they were built with, and up to 5.17 that used jasypt 1.9.3.
 */
public class JwtEncryptorFormatTest {

    private final Properties made = new Properties();
    private final JwtEncryptor encryptor = new JwtEncryptor();

    @Before
    public void setUp() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("jasypt-texts.properties")) {
            made.load(in);
        }
        setField("encryptJwtYN", true);
        setField("encryptionPassword", made.getProperty("key.plain"));
        encryptor.init();
    }

    private void setField(String name, Object value) throws ReflectiveOperationException {
        final Field field = JwtEncryptor.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(encryptor, value);
    }

    @Test
    public void aTokenEncryptedByJasyptIsRead() {
        final String token = made.getProperty("text.jwt");
        final String encrypted = made.getProperty("basic.plain.jwt");
        assertEquals(token, encryptor.decryptIfConfigured(encrypted));
        assertEquals(token, encryptor.decryptIfInvalidFormat(encrypted));
    }

    @Test
    public void aTokenIsEncryptedInAnotherWayEachTime() {
        final String token = made.getProperty("text.jwt");
        final String first = encryptor.encryptIfConfigured(token);
        final String second = encryptor.encryptIfConfigured(token);
        assertNotEquals(first, second);
        assertEquals(token, encryptor.decryptIfConfigured(first));
        assertEquals(token, encryptor.decryptIfConfigured(second));
        assertEquals(made.getProperty("basic.plain.jwt").length(), first.length());
    }
}
