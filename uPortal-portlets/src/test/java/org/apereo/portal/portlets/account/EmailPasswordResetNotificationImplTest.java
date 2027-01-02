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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** The reset email's log lines name the account, never the link, which carries the token. */
public class EmailPasswordResetNotificationImplTest {

    @TempDir private Path directory;

    private static final String TOKEN = "Tok3nInTheResetLink9";

    private final JavaMailSenderImpl mailSender = mock(JavaMailSenderImpl.class);
    private final ILocalAccountPerson account = mock(ILocalAccountPerson.class);
    private final EmailPasswordResetNotificationImpl notification =
            new EmailPasswordResetNotificationImpl();

    public EmailPasswordResetNotificationImplTest() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        final MessageSource messageSource = mock(MessageSource.class);
        when(messageSource.getMessage(anyString(), any(), any(Locale.class))).thenReturn("text");
        when(account.getName()).thenReturn("rhea");
        when(account.getAttributeValue(ILocalAccountPerson.ATTR_MAIL))
                .thenReturn("rhea@example.org");
        notification.setMailSender(mailSender);
        notification.setMessageSource(messageSource);
        notification.setPortalEmailAddress("portal@example.org");
        // The portal's template is in uPortal-webapp, which tests here can't load
        notification.setTemplateDir("templates/password-reset");
    }

    private static URL resetUrl() throws Exception {
        return new URL(
                "https://portal.example.org/uPortal/p/login/max/render.uP"
                        + "?pP_username=rhea&pP_loginToken="
                        + TOKEN);
    }

    /** Forgot Password's success path: the account's address gets the link. */
    @Test
    public void sendsTheLinkToTheAccountsAddress() throws Exception {
        notification.sendNotification(resetUrl(), account, Locale.US);

        final ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        assertEquals(
                "rhea@example.org",
                sent.getValue().getRecipients(Message.RecipientType.TO)[0].toString());
    }

    /** The body of the email for a template */
    private String body(String template) throws Exception {
        Files.writeString(directory.resolve("mine.st"), template);
        notification.setTemplateDir(directory.toString());
        notification.setTemplateName("mine");
        notification.sendNotification(new URL("https://x.example/?a=1&b=$2"), account, Locale.US);

        final ArgumentCaptor<MimeMessage> sent = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(sent.capture());
        Object content = sent.getValue().getContent();
        while (content instanceof Multipart parts) {
            content = parts.getBodyPart(0).getContent();
        }
        return content.toString().replace("\r\n", "\n");
    }

    @Test
    public void fillsInTheTemplate() throws Exception {
        when(account.getAttributeValue(ILocalAccountPerson.ATTR_DISPLAY_NAME))
                .thenReturn("Zo\u00eb $url$ \\1");

        assertEquals(
                """
                <p>Bonjour Zo\u00eb $url$ \\1, \u00e7a co\u00fbte $5.</p>

                  <a href="https://x.example/?a=1&b=$2">https://x.example/?a=1&b=$2</a>""",
                body(
                        """
                        mine(displayName, url) ::= <<
                        <p>Bonjour $displayName$, \u00e7a co\u00fbte \\$5.</p>

                          <a href="$url$">$url$</a>
                        >>
                        """));
    }

    @Test
    public void fillsInATemplateOnOneLine() throws Exception {
        assertEquals("rhea", body("mine (displayName,url)::=<<$displayName$>>"));
    }

    @Test
    public void fillsInATemplateWithComments() throws Exception {
        assertEquals(
                "rhea \\ > https://x.example/?a=1&b=$2",
                body(
                        """
                        /* (c) 2027
                           Example University */
                        // for the mail
                        mine(displayName, url) ::= <<$ displayName $ \\\\ \\> $url$>>
                        // the end"""));
    }

    /** An email with $if(...)$ in its text, or without the link, would be worse than an error. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "mine(displayName, url) ::= <<$if(displayName)$Dear you$endif$>>",
                "mine(displayName, url) ::= <<$displayname$>>",
                "mine(displayName, url) ::= <<$url$ costs $5>>",
                "<p>$displayName$</p>",
                "mine(displayName, url) ::= <<$url$>>\nother() ::= <<x>>"
            })
    public void sendsNothingIfItCantFillInTheTemplate(String template) {
        final MailSendException error = assertThrows(MailSendException.class, () -> body(template));

        assertTrue(error.getCause().getMessage().contains("The template mine "));
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    /** The caller learns of a failed send. The error has the account name, and never the token. */
    @Test
    public void reportsAFailedSendWithoutTheToken() throws Exception {
        final URL url = resetUrl();
        doThrow(new MailSendException("Mail server connection failed"))
                .when(mailSender)
                .send(any(MimeMessage.class));

        final MailException error =
                assertThrows(
                        MailException.class,
                        () -> notification.sendNotification(url, account, Locale.US));

        assertTrue(error.toString().contains("rhea"));
        assertFalse(error.toString().contains(TOKEN), error.toString());
    }

    @Test
    public void logsNoResetToken() throws Exception {
        final Logger logger =
                (Logger) LoggerFactory.getLogger(EmailPasswordResetNotificationImpl.class);
        final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        final Level level = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        try {
            notification.sendNotification(resetUrl(), account, Locale.US);
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(level);
        }

        assertFalse(appender.list.isEmpty());
        assertTrue(appender.list.get(0).getFormattedMessage().contains("rhea"));
        for (ILoggingEvent event : appender.list) {
            assertFalse(event.getFormattedMessage().contains(TOKEN), event.getFormattedMessage());
        }
    }
}
