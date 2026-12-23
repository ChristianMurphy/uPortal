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
package org.apereo.portal.portlets.account;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apereo.portal.persondir.ILocalAccountDao;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.apereo.portal.portletpublishing.xml.Preference;
import org.junit.Before;
import org.junit.Test;
import org.springframework.binding.message.DefaultMessageContext;
import org.springframework.binding.message.Message;
import org.springframework.binding.message.MessageContext;
import org.springframework.context.support.StaticMessageSource;

/** The checks Web Flow runs on the edit-account form. */
public class PersonFormValidatorTest {

    private PersonFormValidator validator;
    private ILocalAccountDao accountDao;

    @Before
    public void setUp() {
        accountDao = mock(ILocalAccountDao.class);
        final ILocalAccountPerson account = mock(ILocalAccountPerson.class);
        when(accountDao.getPerson("taken")).thenReturn(account);

        validator = new PersonFormValidator();
        validator.setLocalAccountDao(accountDao);
    }

    private static PersonForm form(long id, String password, String confirmPassword) {
        final PersonForm form = new PersonForm(Collections.<Preference>emptyList());
        form.setId(id);
        form.setUsername("selma");
        form.setPassword(password);
        form.setConfirmPassword(confirmPassword);
        return form;
    }

    /** The message codes the validator added, in order. */
    private static List<String> codes(MessageContext context) {
        final List<String> codes = new ArrayList<>();
        for (Message message : context.getAllMessages()) {
            codes.add(message.getText());
        }
        return codes;
    }

    private static MessageContext context() {
        final StaticMessageSource source = new StaticMessageSource();
        source.setUseCodeAsDefaultMessage(true);
        return new DefaultMessageContext(source);
    }

    private List<String> editLocalAccount(PersonForm form) {
        final MessageContext context = context();
        validator.validateEditLocalAccount(form, context);
        return codes(context);
    }

    @Test
    public void userAdministrationNeedsNoCurrentPassword() {
        assertEquals(
                Collections.emptyList(), editLocalAccount(form(42L, "n3w-Secret", "n3w-Secret")));
    }

    @Test
    public void userAdministrationNeedsANameForANewAccount() {
        for (String blank : new String[] {null, "", " ", "\u00a0"}) {
            final PersonForm form = form(-1L, "", "");
            form.setUsername(blank);
            assertEquals(
                    Collections.singletonList("please.enter.username"), editLocalAccount(form));
        }
    }

    @Test
    public void userAdministrationRefusesATakenNameForANewAccount() {
        final PersonForm form = form(-1L, "", "");
        form.setUsername("taken");
        assertEquals(Collections.singletonList("username.in.use"), editLocalAccount(form));
    }

    @Test
    public void userAdministrationRefusesAConfirmationThatDiffers() {
        assertEquals(
                Collections.singletonList("passwords.must.match"),
                editLocalAccount(form(42L, "n3w-Secret", "typo")));
    }
}
