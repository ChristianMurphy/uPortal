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

/** Finds text that shows nothing. A no-break space is a space, and Java's white space lacks it. */
public final class BlankText {

    private BlankText() {}

    /** Whether the text is missing, empty, or has only spaces of any kind. */
    public static boolean looksBlank(String text) {
        return text == null || text.codePoints().allMatch(BlankText::isBlank);
    }

    /** Whether the text starts or ends with a space of any kind. */
    public static boolean hasBlankEnd(String text) {
        return !text.isEmpty()
                && (isBlank(text.codePointAt(0)) || isBlank(text.codePointBefore(text.length())));
    }

    private static boolean isBlank(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint);
    }
}
