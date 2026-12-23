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
package org.apereo.portal.portlets.portletadmin;

import static org.junit.Assert.assertEquals;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import org.junit.Test;

public class PortletDefinitionFormTest {

    @Test
    public void keepsTheTimeOfAPlannedDate() {
        for (final int hour : new int[] {0, 1, 11, 12, 13, 23}) {
            final Date date =
                    Date.from(
                            LocalDateTime.of(2031, 5, 6, hour, 30)
                                    .atZone(ZoneId.systemDefault())
                                    .toInstant());
            final PortletDefinitionForm form = new PortletDefinitionForm();

            form.setPublishDateTime(date);
            form.setExpirationDateTime(date);

            assertEquals(date, form.getPublishDateTime());
            assertEquals(date, form.getExpirationDateTime());
        }
    }
}
