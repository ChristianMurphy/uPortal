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
package org.apereo.portal.portlets.translator;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Locale;
import javax.portlet.ResourceResponse;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.i18n.dao.IMessageDao;
import org.junit.Before;
import org.junit.Test;

public class MessageEntityTranslationControllerTest {

    private MessageEntityTranslationController controller;
    private IMessageDao messageDao;
    private ResourceResponse response;

    @Before
    public void setUp() {
        messageDao = mock(IMessageDao.class);
        response = mock(ResourceResponse.class);
        final LocaleManagerFactory localeManagerFactory = mock(LocaleManagerFactory.class);
        when(localeManagerFactory.parseLocale("fr")).thenReturn(Locale.FRENCH);
        controller = new MessageEntityTranslationController();
        controller.setMessageDao(messageDao);
        controller.setLocaleManagerFactory(localeManagerFactory);
    }

    @Test
    public void storesANewMessage() {
        controller.postTranslation("greeting", "fr", "Bonjour", response);
        verify(messageDao).createMessage("greeting", Locale.FRENCH, "Bonjour");
        verifyNoInteractions(response);
    }

    @Test
    public void refusesABlankValue() {
        controller.postTranslation("greeting", "fr", "  ", response);
        verifyNoInteractions(messageDao);
        verify(response).setProperty(ResourceResponse.HTTP_STATUS_CODE, "400");
    }

    @Test
    public void refusesABlankCode() {
        controller.postTranslation(" ", "fr", "Bonjour", response);
        verifyNoInteractions(messageDao);
        verify(response).setProperty(ResourceResponse.HTTP_STATUS_CODE, "400");
    }
}
