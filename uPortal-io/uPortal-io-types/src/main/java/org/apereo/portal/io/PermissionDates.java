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

import java.sql.Timestamp;
import java.sql.Types;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Date;
import javax.sql.DataSource;
import org.dom4j.Element;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameterValue;

/**
 * The start and the end of a permission, as the attributes {@code effective} and {@code expires} of
 * a target in the file of a permission set. Both are optional, and written in UTC.
 */
public final class PermissionDates {

    private static final String EFFECTIVE = "effective";
    private static final String EXPIRES = "expires";

    private PermissionDates() {}

    /** Adds the dates that aren't null to the target. */
    public static void write(Element target, Object effective, Object expires) {
        target.addAttribute(EFFECTIVE, text(effective));
        target.addAttribute(EXPIRES, text(expires));
    }

    /**
     * Stores the dates of a target, if it has one. Without any, the stored dates stay: before 6.0
     * an export left them out, and such a file must not make a permission last forever.
     */
    public static void store(
            DataSource portalDb,
            String owner,
            Object principalType,
            String principal,
            String activity,
            String targetKey,
            Element target) {
        final Timestamp effective = timestamp(target, EFFECTIVE);
        final Timestamp expires = timestamp(target, EXPIRES);
        if (effective == null && expires == null) {
            return;
        }
        new JdbcTemplate(portalDb)
                .update(
                        "UPDATE UP_PERMISSION SET EFFECTIVE = ?, EXPIRES = ? WHERE OWNER = ?"
                                + " AND PRINCIPAL_TYPE = ? AND PRINCIPAL_KEY = ? AND ACTIVITY = ?"
                                + " AND TARGET = ?",
                        new SqlParameterValue(Types.TIMESTAMP, effective),
                        new SqlParameterValue(Types.TIMESTAMP, expires),
                        owner,
                        Integer.valueOf(principalType.toString()),
                        principal,
                        activity,
                        targetKey);
    }

    private static Timestamp timestamp(Element target, String name) {
        final String text = target.attributeValue(name);
        if (text == null) {
            return null;
        }
        try {
            return Timestamp.from(OffsetDateTime.parse(text).toInstant());
        } catch (DateTimeException e) {
            throw new IllegalArgumentException(
                    "The date in "
                            + name
                            + "=\""
                            + text
                            + "\" of a permission isn't like 2026-08-31T22:00:00Z",
                    e);
        }
    }

    private static String text(Object date) {
        if (date == null) {
            return null;
        }
        return Instant.ofEpochMilli(asDate(date).getTime()).toString();
    }

    /** MySQL's driver gives a LocalDateTime, and Oracle's a class of its own. */
    private static Date asDate(Object date) {
        if (date instanceof Date) {
            return (Date) date;
        }
        if (date instanceof LocalDateTime) {
            return Timestamp.valueOf((LocalDateTime) date);
        }
        try {
            return (Date) date.getClass().getMethod("timestampValue").invoke(date);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Not a date: " + date.getClass(), e);
        }
    }
}
