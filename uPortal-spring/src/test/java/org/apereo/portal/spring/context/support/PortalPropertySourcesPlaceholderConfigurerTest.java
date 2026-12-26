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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.beans.factory.support.BeanDefinitionBuilder;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

public class PortalPropertySourcesPlaceholderConfigurerTest {

    PortalPropertySourcesPlaceholderConfigurer propConfig =
            new PortalPropertySourcesPlaceholderConfigurer();
    Properties props = new Properties();

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Before
    public void init() {
        props.clear();
        props.setProperty("dev.url", "https://github.com/");
        props.setProperty("dev.user", "bjagg");
        props.setProperty("doc.url", "https://github.io/");
        props.setProperty("doc.user", "jhelwig");
        props.setProperty("user", "jwick");
    }

    @Test
    public void testNoEnvVar() {
        propConfig.honorClusterOverrides("", props);
        assertEquals("props has same size", 5, props.size());
        assertEquals(
                "dev.url is still https://github.com/",
                "https://github.com/",
                props.getProperty("dev.url"));
        assertEquals(
                "dev.user is still https://github.com/", "bjagg", props.getProperty("dev.user"));
        assertEquals(
                "doc.url is still https://github.com/",
                "https://github.io/",
                props.getProperty("doc.url"));
        assertEquals(
                "doc.user is still https://github.com/", "jhelwig", props.getProperty("doc.user"));
        assertEquals("user is still https://github.com/", "jwick", props.getProperty("user"));
    }

    @Test
    public void testDev() {
        propConfig.honorClusterOverrides("dev", props);
        assertEquals("props has same size", 6, props.size());
        assertEquals(
                "dev.url is still https://github.com/",
                "https://github.com/",
                props.getProperty("dev.url"));
        assertEquals(
                "dev.user is still https://github.com/", "bjagg", props.getProperty("dev.user"));
        assertEquals(
                "doc.url is still https://github.com/",
                "https://github.io/",
                props.getProperty("doc.url"));
        assertEquals(
                "doc.user is still https://github.com/", "jhelwig", props.getProperty("doc.user"));
        assertEquals(
                "url is now https://github.com/", "https://github.com/", props.getProperty("url"));
        assertEquals("user is now https://github.com/", "bjagg", props.getProperty("user"));
    }

    @Test
    public void testDoc() {
        propConfig.honorClusterOverrides("doc", props);
        assertEquals("props has same size", 6, props.size());
        assertEquals(
                "dev.url is still https://github.com/",
                "https://github.com/",
                props.getProperty("dev.url"));
        assertEquals(
                "dev.user is still https://github.com/", "bjagg", props.getProperty("dev.user"));
        assertEquals(
                "doc.url is still https://github.com/",
                "https://github.io/",
                props.getProperty("doc.url"));
        assertEquals(
                "doc.user is still https://github.com/", "jhelwig", props.getProperty("doc.user"));
        assertEquals(
                "url is now https://github.com/", "https://github.io/", props.getProperty("url"));
        assertEquals("user is now https://github.com/", "jhelwig", props.getProperty("user"));
    }

    /**
     * Values that jasypt 1.9.3 encrypted with the key CHANGEME, in the ways a file may have them.
     */
    @Test
    public void valuesEncryptedWithJasyptAreRead() throws IOException {
        props.setProperty("secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        props.setProperty("spaces", " ENC(oZmRK3mEJJdiw95guAEIsg==) ");
        props.setProperty("empty", "ENC(r9uNcs1Bv6Nc0RtaDD/clA==)");
        props.setProperty("notEncrypted", "oZmRK3mEJJdiw95guAEIsg==");
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("CHANGEME", null);
        assertEquals("secret", merged.getProperty("secret"));
        assertEquals("secret", merged.getProperty("spaces"));
        assertEquals("", merged.getProperty("empty"));
        assertEquals("oZmRK3mEJJdiw95guAEIsg==", merged.getProperty("notEncrypted"));
        assertEquals("jwick", merged.getProperty("user", "default"));
        assertEquals("default", merged.getProperty("missing", "default"));
        // As Spring reads them
        assertEquals("secret", new PropertiesPropertySource("test", merged).getProperty("secret"));
    }

    @Test
    public void anEncryptedValueMayBeForOneCluster() throws IOException {
        props.setProperty("secret", "for the others");
        props.setProperty("dev.secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("CHANGEME", null);
        propConfig.honorClusterOverrides("dev", merged);
        assertEquals("secret", merged.getProperty("secret"));
    }

    @Test
    public void withoutAKeyNoValueIsDecrypted() throws IOException {
        props.setProperty("secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        propConfig.setProperties(props);

        assertEquals(
                "ENC(oZmRK3mEJJdiw95guAEIsg==)",
                propConfig.mergeProperties(null, null).getProperty("secret"));
    }

    @Test
    public void aValueOfAnotherKeyNamesTheProperty() throws IOException {
        props.setProperty("secret", "ENC(oZmRK3mEJJdiw95guAEIsg==)");
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("another key", null);
        assertEquals("another value is still read", "jwick", merged.getProperty("user"));
        final IllegalArgumentException e =
                assertThrows(IllegalArgumentException.class, () -> merged.getProperty("secret"));
        assertTrue(e.getMessage(), e.getMessage().contains("property secret "));
        assertTrue(e.getMessage(), e.getMessage().contains("ivGenerator"));
        assertFalse(e.getMessage(), e.getMessage().contains("another key"));
    }

    @Test
    public void propertiesStartingWithAPrefixAreResolved() {
        props.setProperty("base", "https://example.org");
        props.setProperty("site.a", "${base}/a");
        props.setProperty("site.b.c", "plain");
        propConfig.setProperties(props);
        propConfig.setEnvironment(new StandardEnvironment());
        propConfig.postProcessBeanFactory(new DefaultListableBeanFactory());

        final Map<String, String> expected = new HashMap<>();
        expected.put("a", "https://example.org/a");
        expected.put("b.c", "plain");
        assertEquals(expected, propConfig.getPropertiesStartingWith("site."));
    }

    /** As Kubernetes mounts a secret: links to files in a directory that is replaced as a whole. */
    @Test
    public void aDirectoryHasOneFileForEachSecret() throws IOException {
        final Path directory = folder.getRoot().toPath();
        final Path data = Files.createDirectory(directory.resolve("..2026_12_26"));
        Files.writeString(data.resolve("hibernate.connection.password"), "päss word \n");
        Files.writeString(data.resolve("user"), "two\nlines\n\n");
        Files.writeString(data.resolve("key"), "ENC(oZmRK3mEJJdiw95guAEIsg==)\n");
        Files.createSymbolicLink(directory.resolve("..data"), data.getFileName());
        for (final String name : new String[] {"hibernate.connection.password", "user", "key"}) {
            Files.createSymbolicLink(directory.resolve(name), Path.of("..data", name));
        }
        Files.createDirectory(directory.resolve("subdirectory"));
        propConfig.setProperties(props);

        final Properties merged = propConfig.mergeProperties("CHANGEME", directory.toString());

        assertEquals("päss word ", merged.getProperty("hibernate.connection.password"));
        assertEquals("wins over a properties file", "two\nlines\n", merged.getProperty("user"));
        assertEquals("secret", merged.getProperty("key"));
        assertEquals("bjagg", merged.getProperty("dev.user"));
        assertEquals(props.size() + 2, merged.size());
    }

    @Test
    public void aMissingDirectoryStopsTheStart() {
        assertThrows(IOException.class, () -> propConfig.mergeProperties(null, "/nowhere"));
    }

    /** The documentation tells sites to use environment variables for secrets. */
    @Test
    public void anEnvironmentVariableWinsOverAProperty() {
        final StandardEnvironment environment = new StandardEnvironment();
        environment
                .getPropertySources()
                .replace(
                        StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                        new SystemEnvironmentPropertySource(
                                StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                                Map.of(
                                        "ORG_APEREO_PORTAL_SOFFIT_JWT_SIGNATUREKEY",
                                        "from the environment")));
        props.setProperty("org.apereo.portal.soffit.jwt.signatureKey", "from the file");
        propConfig.setProperties(props);
        propConfig.setEnvironment(environment);
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerBeanDefinition(
                "key",
                BeanDefinitionBuilder.genericBeanDefinition(String.class)
                        .addConstructorArgValue("${org.apereo.portal.soffit.jwt.signatureKey}")
                        .getBeanDefinition());

        propConfig.postProcessBeanFactory(beans);

        assertEquals("from the environment", beans.getBean("key"));
    }
}
