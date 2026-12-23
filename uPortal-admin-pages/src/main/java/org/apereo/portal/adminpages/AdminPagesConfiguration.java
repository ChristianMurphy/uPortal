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
package org.apereo.portal.adminpages;

import java.nio.charset.StandardCharsets;
import org.apereo.portal.i18n.LocaleManagerLocaleResolver;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurationSupport;
import org.thymeleaf.spring5.SpringTemplateEngine;
import org.thymeleaf.spring5.templateresolver.SpringResourceTemplateResolver;
import org.thymeleaf.spring5.view.ThymeleafViewResolver;
import org.thymeleaf.templatemode.TemplateMode;

/**
 * The context of the admin servlet, which {@code web.xml} maps to {@code /admin/*}. It finds every
 * page's controller in the packages below this one, so a new page doesn't need a change here.
 */
@Configuration
@ComponentScan
public class AdminPagesConfiguration extends WebMvcConfigurationSupport {

    /** Templates are {@code admin-pages/<page>/<view>.html} on the class path. */
    static final String TEMPLATE_PREFIX = "classpath:/admin-pages/";

    private final AdminPageAccessInterceptor accessInterceptor;
    private final MessageSource messageSource;

    public AdminPagesConfiguration(
            AdminPageAccessInterceptor accessInterceptor, MessageSource messageSource) {
        this.accessInterceptor = accessInterceptor;
        this.messageSource = messageSource;
    }

    @Override
    protected void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(accessInterceptor);
    }

    /** The user's locale in the portal, in place of the browser's. */
    @Bean
    @Override
    public LocaleResolver localeResolver() {
        return new LocaleManagerLocaleResolver();
    }

    @Bean
    public SpringResourceTemplateResolver adminPageTemplateResolver() {
        final SpringResourceTemplateResolver resolver = new SpringResourceTemplateResolver();
        resolver.setPrefix(TEMPLATE_PREFIX);
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        return resolver;
    }

    @Bean
    public SpringTemplateEngine adminPageTemplateEngine() {
        final SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(adminPageTemplateResolver());
        engine.setTemplateEngineMessageSource(messageSource);
        return engine;
    }

    @Bean
    public ThymeleafViewResolver adminPageViewResolver() {
        final ThymeleafViewResolver resolver = new ThymeleafViewResolver();
        resolver.setTemplateEngine(adminPageTemplateEngine());
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resolver.setViewClass(AdminPageView.class);
        // Before the view resolvers of the root context, which the servlet also finds
        resolver.setOrder(0);
        return resolver;
    }
}
