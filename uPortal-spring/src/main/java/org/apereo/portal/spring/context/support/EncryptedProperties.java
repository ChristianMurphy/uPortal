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
package org.apereo.portal.spring.context.support;

import java.util.Properties;
import org.apereo.portal.soffit.service.PasswordBasedTextEncryptor;

/**
 * Properties whose values may be encrypted: {@code ENC(...)} around a text that {@link
 * PasswordBasedTextEncryptor} reads. That is what jasypt's {@code EncryptableProperties} read, so
 * values that a site encrypted with jasypt's command line tools stay as they are. A value is
 * decrypted when something asks for it.
 */
class EncryptedProperties extends Properties {

    private static final long serialVersionUID = 1L;

    private static final String PREFIX = "ENC(";
    private static final String SUFFIX = ")";

    private final transient PasswordBasedTextEncryptor encryptor;

    EncryptedProperties(Properties properties, String key) {
        encryptor = new PasswordBasedTextEncryptor();
        encryptor.setPassword(key);
        putAll(properties);
    }

    @Override
    public String getProperty(String name) {
        return decrypt(name, super.getProperty(name));
    }

    @Override
    public synchronized Object get(Object name) {
        final Object value = super.get(name);
        return value instanceof String ? decrypt(name, (String) value) : value;
    }

    private String decrypt(Object name, String value) {
        final String trimmed = value == null ? "" : value.trim();
        if (!trimmed.startsWith(PREFIX) || !trimmed.endsWith(SUFFIX)) {
            return value;
        }
        try {
            return encryptor.decrypt(
                    trimmed.substring(PREFIX.length(), trimmed.length() - SUFFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "The value of the property "
                            + name
                            + " can't be decrypted with the key in "
                            + PortalPropertySourcesPlaceholderConfigurer
                                    .JAYSYPT_ENCRYPTION_KEY_VARIABLE
                            + ". It must be made with jasypt's default algorithm and"
                            + " stringOutputType, and without an ivGenerator",
                    e);
        }
    }
}
