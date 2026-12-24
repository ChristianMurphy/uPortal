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
package org.apereo.portal.hibernate;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import org.hibernate.boot.model.naming.Identifier;
import org.junit.Test;

/** The names are the ones in the databases that uPortal 5 created. */
public class PortalImplicitNamingStrategyTest {

    @Test
    public void naturalIdKeyKeepsItsName() {
        assertEquals("UK_qj79fotsiap16odx3dtad2she", uniqueKey("UP_MUTEX", "_NaturalID"));
        assertEquals("UK_5pdec3and8u5oaoymoo404lba", uniqueKey("UP_PORTLET_TYPE", "_NaturalID"));
    }

    @Test
    public void columnOrderDoesNotMatter() {
        assertEquals(uniqueKey("T", "A", "B"), uniqueKey("T", "B", "A"));
    }

    private static String uniqueKey(String table, String... columns) {
        return PortalImplicitNamingStrategy.constraintName(
                "UK_",
                Identifier.toIdentifier(table),
                columns.length == 1
                        ? Collections.singletonList(Identifier.toIdentifier(columns[0]))
                        : Arrays.asList(
                                Identifier.toIdentifier(columns[0]),
                                Identifier.toIdentifier(columns[1])));
    }
}
