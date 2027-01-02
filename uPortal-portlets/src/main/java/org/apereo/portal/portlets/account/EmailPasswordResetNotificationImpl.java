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

import jakarta.mail.internet.MimeMessage;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.persondir.ILocalAccountPerson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component("emailPasswordResetNotificationImpl")
public class EmailPasswordResetNotificationImpl implements IPasswordResetNotification {
    private static final String COMMENTS = "(?:\\s+|/\\*.*?\\*/|//[^\\n]*)*+";

    /** name(arguments) ::= <<text>>, where a line break after << or before >> isn't in the text */
    private static final Pattern TEMPLATE =
            Pattern.compile(
                    COMMENTS + "\\w+\\s*\\([^)]*\\)\\s*::=\\s*<<\\R?(?>(.*?)\\R?>>)" + COMMENTS,
                    Pattern.DOTALL);

    /** A character after a \, or $name$, or a $ alone, which is an error */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\\\([$\\\\>}])|\\$([^$]*)\\$|\\$");

    protected final Logger log = LoggerFactory.getLogger(getClass());

    private String subjectMessageKey = "reset.your.password";
    private JavaMailSender mailSender;
    private MessageSource messageSource;
    private String portalEmailAddress;
    private String templateDir = "properties/templates";
    private String templateName = "passwordReset";

    /**
     * Set the subject string. Note that this is the i18n key, not a raw text string. eg.
     * reset.your.password
     *
     * @param subjectMessageKey the message key to use as a subject line. Defaults to
     *     "reset.your.password"
     */
    public void setSubjectMessageKey(final String subjectMessageKey) {
        this.subjectMessageKey = subjectMessageKey;
    }

    @Autowired
    public void setMailSender(final JavaMailSenderImpl mailSender) {
        this.mailSender = mailSender;
    }

    @Autowired
    public void setMessageSource(final MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    @jakarta.annotation.Resource(name = "portalEmailAddress")
    public void setPortalEmailAddress(final String portalEmailAddress) {
        this.portalEmailAddress = portalEmailAddress;
    }

    public void setTemplateDir(final String templateDir) {
        this.templateDir = templateDir;
    }

    public void setTemplateName(final String templateName) {
        this.templateName = templateName;
    }

    @Override
    public void sendNotification(URL resetUrl, ILocalAccountPerson account, Locale locale) {
        // The URL carries the account's reset token, so it is not logged
        log.debug("Sending password reset instructions to user {}", account.getName());

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            String email = (String) account.getAttributeValue(ILocalAccountPerson.ATTR_MAIL);
            String subject = messageSource.getMessage(subjectMessageKey, new Object[] {}, locale);
            String body = formatBody(resetUrl, account, locale);

            helper.addTo(email);
            helper.setText(body, true);
            helper.setSubject(subject);
            helper.setFrom(
                    portalEmailAddress,
                    messageSource.getMessage("portal.name", new Object[] {}, locale));

            log.debug(
                    "Sending message to {} from {} subject {}",
                    email,
                    Arrays.toString(message.getFrom()),
                    message.getSubject());
            this.mailSender.send(helper.getMimeMessage());

        } catch (Exception e) {
            throw new MailSendException(
                    "Unable to send the password reset email for account " + account.getName(), e);
        }
    }

    /**
     * Get the body content of the email.
     *
     * @param resetUrl the password reset URL
     * @param account the user account that has had its password reset
     * @param locale the locale of the user who reset the password
     * @return The message body as a string.
     */
    private String formatBody(URL resetUrl, ILocalAccountPerson account, Locale locale)
            throws IOException {
        final String template = readTemplate();
        final Matcher text = TEMPLATE.matcher(template);
        if (!text.matches()) {
            throw new IllegalArgumentException(
                    "The template " + templateName + " isn't of the form name(...) ::= <<text>>");
        }

        final Map<String, String> values = new HashMap<>();
        values.put("displayName", findDisplayNameFromLocalAccountPerson(account));
        values.put("url", resetUrl.toString());

        return PLACEHOLDER
                .matcher(text.group(1))
                .replaceAll(
                        placeholder -> {
                            if (placeholder.group(1) != null) {
                                return Matcher.quoteReplacement(placeholder.group(1));
                            }
                            final String name = StringUtils.strip(placeholder.group(2));
                            if (!values.containsKey(name)) {
                                throw new IllegalArgumentException(
                                        "The template "
                                                + templateName
                                                + " can only have $displayName$ and $url$, and \\$"
                                                + " for a dollar sign. It has "
                                                + placeholder.group());
                            }
                            return Matcher.quoteReplacement(Objects.toString(values.get(name), ""));
                        });
    }

    /** The directory can be one of the file system or of the class path. */
    private String readTemplate() throws IOException {
        final String name = templateName + ".st";
        final Resource file = new FileSystemResource(Path.of(templateDir, name));
        final Resource template =
                file.exists() ? file : new ClassPathResource(templateDir + "/" + name);
        return template.getContentAsString(StandardCharsets.UTF_8);
    }

    /**
     * Determine the name to use in the password reset email that identifies the users whose
     * password has been reset.
     *
     * @param person the account that has had its password reset
     * @return the account holders name
     */
    protected String findDisplayNameFromLocalAccountPerson(ILocalAccountPerson person) {
        Object name = person.getAttributeValue(ILocalAccountPerson.ATTR_DISPLAY_NAME);
        if ((name instanceof String) && !StringUtils.isEmpty((String) name)) {
            return (String) name;
        }

        // if display name is not set, just return username.
        return person.getName();
    }
}
