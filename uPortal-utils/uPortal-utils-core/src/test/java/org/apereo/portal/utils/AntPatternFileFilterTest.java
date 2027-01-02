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
package org.apereo.portal.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.collect.ImmutableSet;
import java.io.File;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** */
public class AntPatternFileFilterTest {
    @Test
    public void testWindowsPathMatching() {
        final Set<String> dataFileIncludes = ImmutableSet.of("**\\*.xml");
        final Set<String> dataFileExcludes = AntPatternFileFilter.DEFAULT_EXCLUDES;

        final AntPatternFileFilter antPatternFileFilter =
                new AntPatternFileFilter(false, true, dataFileIncludes, dataFileExcludes);

        final boolean accepted =
                antPatternFileFilter.accept(
                        null,
                        "C:\\up\\uPortal_trunk\\uportal-war\\src\\main\\data\\default_entities\\portlet\\ImportExportPortlet.portlet.xml");
        assertTrue(accepted);
    }

    @Disabled
    @Test
    public void testExactNameMatching() {
        final Set<String> dataFileIncludes =
                ImmutableSet.of("youtube.portlet.xml", "**/test.xml", "te?.xml", "te*.xml");
        final Set<String> dataFileExcludes = AntPatternFileFilter.DEFAULT_EXCLUDES;

        final AntPatternFileFilter antPatternFileFilter =
                new AntPatternFileFilter(false, true, dataFileIncludes, dataFileExcludes);

        final boolean accepted =
                antPatternFileFilter.accept(
                        null,
                        "/uportal-war/src/main/data/default_entities/portlet/youtube.portlet.xml");
        assertTrue(accepted);
    }

    /** What Apache Ant 1.10.18 said. A slash stands for the separator of the system. */
    @ParameterizedTest
    @CsvSource({
        // include, path below the root, accepted
        "**/*.xml, data/a.xml, true",
        "**/*.xml, a.xml, true",
        "**/*.XML, data/a.xml, true",
        "**/*.xml, data/a.xmlx, false",
        "**/*.xml, data/a.xml/b.txt, false",
        "*.xml, data/a.xml, true",
        "data/*.xml, data/a.xml, false",
        "**/data/*.xml, x/data/a.xml, true",
        "**/data/*.xml, x/data/y/a.txt, false",
        "**/data/*.xml, x/data/y/a.xml, true",
        "**/data/**, x/data, true",
        "**/data/**, x/database/a.xml, false",
        "**/data/**/a.xml, x/data/a.xml, true",
        "**/data/**/b/**/a.xml, data/b/c/b/d/a.xml, true",
        "**/data/, x/data, true",
        "a.xml, data/a.xml, true",
        "a.xml, data/ba.xml, false",
        "data/a.xml, x/data/a.xml, true",
        "te?.xml, data/test.xml, false",
        "**/te?.xml, data/tes.xml, true",
        "**/te?.xml, data/te.xml, false",
        "**/\ud842\udfb7.xml, data/\ud842\udfb7.xml, true",
        "**/a+(b).xml, data/a+(b).xml, true",
        "**/a+(b).xml, data/aabx.xml, false",
        "**/\u00c9*.xml, data/\u00e9t\u00e9.xml, true",
    })
    public void matchesAsAntDid(String include, String path, boolean accepted) {
        final AntPatternFileFilter filter =
                new AntPatternFileFilter(false, false, include, Set.of());
        assertEquals(accepted, filter.accept(null, absolute(path)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"**/**/**/**/*.xml", "**/*a*/**/*a*/**/*.xml", "*a*a*a*a*a*a*a*b"})
    public void isQuickWithManyStars(String include) {
        final AntPatternFileFilter filter =
                new AntPatternFileFilter(false, false, include, Set.of());
        final String path = absolute("data/a/".repeat(100) + "a.txt");
        assertTimeoutPreemptively(
                Duration.ofSeconds(10), () -> assertFalse(filter.accept(null, path)));
    }

    /** An exclude has to match name by name: its star doesn't go across names. */
    @ParameterizedTest
    @CsvSource({
        "**/data/*.xml, x/data/a.xml, true",
        "**/data/*.xml, x/data/y/a.xml, false",
        "*.xml, a.xml, false",
        "*/a.xml, a.xml, true",
        "**/.git/**, x/.git/hooks/a.xml, true",
        "**/.git, x/.git/hooks/a.xml, false",
    })
    public void excludesAsAntDid(String exclude, String path, boolean excluded) {
        final AntPatternFileFilter filter =
                new AntPatternFileFilter(false, false, "**/*", Set.of(exclude));
        assertEquals(!excluded, filter.accept(null, absolute(path)));
    }

    @Test
    public void matchesAnAbsolutePattern() {
        final AntPatternFileFilter filter =
                new AntPatternFileFilter(false, false, absolute("data/**/*.xml"), Set.of());
        assertTrue(filter.accept(null, absolute("data/x/a.xml")));
        assertTrue(filter.accept(null, absolute("data/a.xml")));
        assertFalse(filter.accept(null, absolute("x/data/a.xml")));
    }

    private static String absolute(String path) {
        return (File.separatorChar == '/' ? "/" : "C:\\") + path.replace('/', File.separatorChar);
    }
}
