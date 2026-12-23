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
package org.apereo.portal.spring.web;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.view.ContentNegotiatingViewResolver;

/**
 * Creates the view resolver of mvcServletContext.xml, which the servlet for {@code /api} loads, and
 * renders an answer with each of its views. The other beans of that file need the root context.
 */
public class MvcServletContextViewsTest {

    private static final Map<String, Object> MODEL =
            Map.of("names", new ArrayList<>(Arrays.asList("one", "two")));

    private ContentNegotiatingViewResolver viewResolver;

    @Before
    public void createViewResolver() {
        final DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(beanFactory)
                .loadBeanDefinitions(
                        new ClassPathResource("properties/contexts/servlet/mvcServletContext.xml"));
        final List<String> names =
                Arrays.stream(beanFactory.getBeanDefinitionNames())
                        .filter(
                                name ->
                                        ContentNegotiatingViewResolver.class
                                                .getName()
                                                .equals(
                                                        beanFactory
                                                                .getBeanDefinition(name)
                                                                .getBeanClassName()))
                        .collect(Collectors.toList());
        assertEquals("view resolvers: " + names, 1, names.size());
        viewResolver = beanFactory.getBean(names.get(0), ContentNegotiatingViewResolver.class);
    }

    @After
    public void resetRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    public void aPathWithXmlIsAnsweredInXml() throws Exception {
        final MockHttpServletResponse response = render("/api/names.xml");

        assertEquals("application/xml", response.getContentType());
        assertEquals(
                "<list><string>one</string><string>two</string></list>",
                response.getContentAsString().replaceAll("\\s*\n\\s*", ""));
    }

    @Test
    public void aPathWithJsonIsAnsweredInJson() throws Exception {
        final MockHttpServletResponse response = render("/api/names.json");

        assertEquals("application/json;charset=UTF-8", response.getContentType());
        assertEquals("{\"names\":[\"one\",\"two\"]}", response.getContentAsString());
    }

    private MockHttpServletResponse render(String path) throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        final View view = viewResolver.resolveViewName("names", Locale.US);
        assertNotNull("a view for " + path, view);

        final MockHttpServletResponse response = new MockHttpServletResponse();
        view.render(MODEL, request, response);
        return response;
    }
}
