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
package org.apereo.portal.adminpages.translator;

import java.text.MessageFormat;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javax.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apereo.portal.adminpages.AdminPage;
import org.apereo.portal.adminpages.AdminPageFrame;
import org.apereo.portal.adminpages.Notice;
import org.apereo.portal.i18n.Message;
import org.apereo.portal.i18n.dao.IMessageDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlets.localization.LocaleBean;
import org.apereo.portal.portlets.localization.UserLocaleHelper;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Translates the title, name and description of portlets, and the messages in the database, into
 * the portal's languages. The URL has the kind, the language and the entry.
 */
@AdminPage("translator")
public class TranslatorController {

    private static final String PORTLET = "portlet";
    private static final String MESSAGE = "message";
    private static final String TOO_LONG = "admin.translator.too-long";

    // The lengths of the columns
    private static final int TITLE_LENGTH = 128;
    private static final int DESCRIPTION_LENGTH = 255;
    private static final int CODE_LENGTH = 128;
    private static final int VALUE_LENGTH = 1024;

    private final IPortletDefinitionDao portletDefinitionDao;
    private final IMessageDao messageDao;
    private final UserLocaleHelper userLocaleHelper;
    private final TranslatorAccess access;

    public TranslatorController(
            IPortletDefinitionDao portletDefinitionDao,
            IMessageDao messageDao,
            UserLocaleHelper userLocaleHelper,
            TranslatorAccess access) {
        this.portletDefinitionDao = portletDefinitionDao;
        this.messageDao = messageDao;
        this.userLocaleHelper = userLocaleHelper;
        this.access = access;
    }

    @GetMapping
    public String list(
            @RequestParam(defaultValue = PORTLET) String kind,
            @RequestParam(required = false) @Nullable String language,
            HttpServletRequest request,
            Locale locale,
            Model model) {
        final List<LocaleBean> languages = userLocaleHelper.getLocales(locale);
        model.addAttribute("languages", languages);
        model.addAttribute(
                "language", language != null ? getLanguage(language, locale) : languages.get(0));
        model.addAttribute("kind", kind);
        model.addAttribute("messagesAllowed", access.canTranslateMessages(request));
        if (MESSAGE.equals(kind)) {
            checkMessages(request);
            model.addAttribute(
                    "codes", messageDao.getCodes().stream().sorted().collect(Collectors.toList()));
        } else {
            model.addAttribute(
                    "portlets",
                    portletDefinitionDao.getPortletDefinitions().stream()
                            .filter(portlet -> access.canTranslate(request, portlet))
                            .sorted(
                                    Comparator.comparing(
                                            IPortletDefinition::getTitle,
                                            String.CASE_INSENSITIVE_ORDER))
                            .collect(Collectors.toList()));
        }
        return "translator/list";
    }

    @GetMapping("/portlet/{language}/{fname}")
    public String showPortlet(
            @PathVariable("language") String languageCode,
            @PathVariable("fname") String fname,
            HttpServletRequest request,
            Locale locale,
            Model model) {
        final LocaleBean language = getLanguage(languageCode, locale);
        final IPortletDefinition portlet = getPortlet(fname, request);
        final String code = language.getCode();
        return showPortlet(
                language,
                portlet,
                portlet.getTitle(code),
                portlet.getName(code),
                portlet.getDescription(code),
                model);
    }

    @PostMapping("/portlet/{language}/{fname}")
    public String savePortlet(
            @PathVariable("language") String languageCode,
            @PathVariable("fname") String fname,
            @RequestParam(defaultValue = "") String title,
            @RequestParam(defaultValue = "") String name,
            @RequestParam(defaultValue = "") String description,
            HttpServletRequest request,
            Locale locale,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        final LocaleBean language = getLanguage(languageCode, locale);
        final IPortletDefinition portlet = getPortlet(fname, request);
        if (title.length() > TITLE_LENGTH
                || name.length() > TITLE_LENGTH
                || description.length() > DESCRIPTION_LENGTH) {
            return showPortlet(language, portlet, title, name, description, model);
        }
        final String code = language.getCode();
        portlet.addLocalizedTitle(code, translation(title, portlet.getTitle()));
        portlet.addLocalizedName(code, translation(name, portlet.getName()));
        portlet.addLocalizedDescription(code, translation(description, portlet.getDescription()));
        portletDefinitionDao.savePortletDefinition(portlet);
        return saved(
                PORTLET,
                language,
                "portlet.definition.translation.has.been.succesfully.saved",
                page,
                redirectAttributes);
    }

    /** Without a code, the form is for a new message. */
    @GetMapping("/message/{language}")
    public String showMessage(
            @PathVariable("language") String languageCode,
            @RequestParam(defaultValue = "") String code,
            HttpServletRequest request,
            Locale locale,
            Model model) {
        checkMessages(request);
        final LocaleBean language = getLanguage(languageCode, locale);
        final Message message =
                code.isEmpty() ? null : messageDao.getMessage(code, language.getLocale());
        return showMessage(
                language,
                code.isEmpty(),
                field(code, CODE_LENGTH, null),
                field(message != null ? message.getValue() : "", VALUE_LENGTH, null),
                model);
    }

    @PostMapping("/message/{language}")
    public String saveMessage(
            @PathVariable("language") String languageCode,
            @RequestParam(defaultValue = "false") boolean added,
            @RequestParam(defaultValue = "") String code,
            @RequestParam(defaultValue = "") String value,
            HttpServletRequest request,
            Locale locale,
            AdminPageFrame page,
            Model model,
            RedirectAttributes redirectAttributes) {
        checkMessages(request);
        final LocaleBean language = getLanguage(languageCode, locale);
        final String newCode = code.trim();
        final Field codeField =
                field(
                        newCode,
                        CODE_LENGTH,
                        newCode.isEmpty() ? "admin.translator.code-missing" : null);
        final Field valueField = field(value, VALUE_LENGTH, findProblem(value));
        if (codeField.isInvalid() || valueField.isInvalid()) {
            return showMessage(language, added, codeField, valueField, model);
        }
        final Message message = messageDao.getMessage(newCode, language.getLocale());
        if (message != null) {
            message.setValue(value);
            messageDao.updateMessage(message);
        } else {
            messageDao.createMessage(newCode, language.getLocale(), value);
        }
        return saved(
                MESSAGE,
                language,
                "message.translation.has.been.succesfully.saved",
                page,
                redirectAttributes);
    }

    private static String showPortlet(
            LocaleBean language,
            IPortletDefinition portlet,
            String title,
            String name,
            @Nullable String description,
            Model model) {
        model.addAttribute("language", language);
        model.addAttribute("portlet", portlet);
        model.addAttribute("title", field(title, TITLE_LENGTH, null));
        model.addAttribute("name", field(name, TITLE_LENGTH, null));
        model.addAttribute(
                "description",
                field(StringUtils.defaultString(description), DESCRIPTION_LENGTH, null));
        return "translator/portlet";
    }

    private static String showMessage(
            LocaleBean language, boolean added, Field code, Field value, Model model) {
        model.addAttribute("language", language);
        model.addAttribute("added", added);
        model.addAttribute("code", code);
        model.addAttribute("value", value);
        return "translator/message";
    }

    private static String saved(
            String kind,
            LocaleBean language,
            String notice,
            AdminPageFrame page,
            RedirectAttributes redirectAttributes) {
        Notice.success(redirectAttributes, notice);
        redirectAttributes.addAttribute("kind", kind);
        redirectAttributes.addAttribute("language", language.getCode());
        return "redirect:" + page.getPath();
    }

    /**
     * The text to store, or {@code null} for no translation. A text that is blank or the original
     * one isn't a translation, so that a later change of the original shows.
     */
    private static @Nullable String translation(String text, @Nullable String original) {
        return StringUtils.isBlank(text) || text.equals(original) ? null : text;
    }

    private static Field field(String value, int length, @Nullable String error) {
        return new Field(
                value, length, error == null && value.length() > length ? TOO_LONG : error);
    }

    /** The portal reads a message with arguments as a MessageFormat, and fails on a wrong one. */
    private static @Nullable String findProblem(String value) {
        if (StringUtils.isBlank(value)) {
            return "admin.translator.value-missing";
        }
        try {
            new MessageFormat(value);
            return null;
        } catch (IllegalArgumentException e) {
            return "admin.translator.value-invalid";
        }
    }

    private LocaleBean getLanguage(String code, Locale locale) {
        return userLocaleHelper.getLocales(locale).stream()
                .filter(language -> language.getCode().equals(code))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private IPortletDefinition getPortlet(String fname, HttpServletRequest request) {
        final IPortletDefinition portlet = portletDefinitionDao.getPortletDefinitionByFname(fname);
        if (portlet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!access.canTranslate(request, portlet)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return portlet;
    }

    private void checkMessages(HttpServletRequest request) {
        if (!access.canTranslateMessages(request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    /** The value of a text field, and what is wrong with it. */
    public static final class Field {
        private final String value;
        private final int length;
        private final @Nullable String error;

        private Field(String value, int length, @Nullable String error) {
            this.value = value;
            this.length = length;
            this.error = error;
        }

        public String getValue() {
            return value;
        }

        /** How many characters the field takes. */
        public int getLength() {
            return length;
        }

        /** The message key of what is wrong, or {@code null}. */
        public @Nullable String getError() {
            return error;
        }

        public boolean isInvalid() {
            return error != null;
        }
    }
}
