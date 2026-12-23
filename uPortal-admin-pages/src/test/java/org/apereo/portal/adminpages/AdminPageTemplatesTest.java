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
package org.apereo.portal.adminpages;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/** The rules for every template of the admin pages. A new page is checked without a change here. */
@RunWith(Parameterized.class)
public class AdminPageTemplatesTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/admin-pages");

    private static final Pattern MESSAGE_KEY = Pattern.compile("#\\{([A-Za-z][\\w.-]*)");
    private static final Pattern UNESCAPED = Pattern.compile("th:utext|\\[\\(");
    private static final Pattern LETTERS = Pattern.compile("\\p{L}{2,}");

    @Parameters(name = "{0}")
    public static Collection<Path> templates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            final List<Path> result =
                    files.filter(file -> file.toString().endsWith(".html"))
                            .map(TEMPLATES::relativize)
                            .sorted()
                            .collect(Collectors.toList());
            assertFalse("No templates in " + TEMPLATES.toAbsolutePath(), result.isEmpty());
            return result;
        }
    }

    private final String source;
    private final Document template;

    public AdminPageTemplatesTest(Path file) throws IOException {
        source =
                Files.readString(TEMPLATES.resolve(file), StandardCharsets.UTF_8)
                        .replaceAll("(?s)<!--/\\*.*?\\*/-->", "");
        template = Jsoup.parse(source);
    }

    @Test
    public void escapesEveryValue() {
        assertFalse("th:utext and [(...)] don't escape", UNESCAPED.matcher(source).find());
    }

    /** So that a site can turn on a content security policy without 'unsafe-inline'. */
    @Test
    public void hasNoInlineScriptsOrStyles() {
        final List<String> inline = new ArrayList<>();
        for (final Element element : template.getAllElements()) {
            if ("style".equals(element.normalName())
                    || "script".equals(element.normalName())
                            && !(element.hasAttr("src") || element.hasAttr("th:src"))) {
                inline.add(element.outerHtml());
            }
            for (final Attribute attribute : element.attributes()) {
                final String name =
                        attribute.getKey().toLowerCase(Locale.ROOT).replaceFirst("^th:", "");
                if (name.startsWith("on")
                        || name.startsWith("style")
                        || attribute.getValue().trim().startsWith("javascript:")) {
                    inline.add(attribute.toString());
                }
            }
        }
        assertEquals(List.of(), inline);
    }

    /** Text between the tags is only a sample for the reader of the template. */
    @Test
    public void takesEveryTextFromTheMessages() {
        final List<String> texts = new ArrayList<>();
        for (final Element element : template.getAllElements()) {
            for (final TextNode text : element.textNodes()) {
                if (LETTERS.matcher(text.text()).find()
                        && element.parents().stream()
                                .noneMatch(AdminPageTemplatesTest::replacesItsText)
                        && !replacesItsText(element)) {
                    texts.add(text.text().trim());
                }
            }
        }
        for (final Element element : template.getAllElements()) {
            for (final String name : List.of("alt", "aria-label", "placeholder", "title")) {
                if (LETTERS.matcher(element.attr(name)).find() && !element.hasAttr("th:" + name)) {
                    texts.add(name + "=" + element.attr(name));
                }
            }
        }
        assertEquals(List.of(), texts);
    }

    @Test
    public void findsItsMessagesInEnglishSpanishAndFrench() throws IOException {
        final TreeSet<String> missing = new TreeSet<>();
        for (final String bundle : List.of("Messages", "Messages_es", "Messages_fr")) {
            final Properties messages = AdminPageMessagesTest.messages(bundle);
            final Matcher key = MESSAGE_KEY.matcher(source);
            while (key.find()) {
                if (!messages.containsKey(key.group(1))) {
                    missing.add(bundle + ": " + key.group(1));
                }
            }
        }
        assertEquals(new TreeSet<String>(), missing);
    }

    private static boolean replacesItsText(Element element) {
        return element.hasAttr("th:text") || element.hasAttr("th:replace") && !isPage(element);
    }

    /** The root element of a page is replaced by the layout, with the page's content in it. */
    private static boolean isPage(Element element) {
        return "html".equals(element.normalName());
    }
}
