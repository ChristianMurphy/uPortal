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
package org.apereo.portal.io;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.dom4j.DocumentHelper;
import org.dom4j.Element;
import org.junit.Test;

public class PermissionDatesTest {

    private static final Instant START = Instant.parse("2026-08-31T22:00:00Z");

    /** Each driver gives the same date in a class of its own choice. */
    @Test
    public void writesTheDateOfEachDriverInUtc() {
        assertEquals(START.toString(), effective(Timestamp.from(START)));
        assertEquals(
                START.toString(),
                effective(LocalDateTime.ofInstant(START, ZoneId.systemDefault())));
        assertEquals(START.toString(), effective(new OracleDate()));
    }

    @Test
    public void leavesOutADateThatIsNull() {
        assertNull(effective(null));
    }

    private static String effective(Object date) {
        final Element target = DocumentHelper.createElement("target");
        PermissionDates.write(target, date, null);
        assertNull(target.attributeValue("expires"));
        return target.attributeValue("effective");
    }

    public static class OracleDate {
        public Timestamp timestampValue() {
            return Timestamp.from(START);
        }
    }
}
