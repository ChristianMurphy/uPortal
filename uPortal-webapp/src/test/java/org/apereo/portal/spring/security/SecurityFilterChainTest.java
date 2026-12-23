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
package org.apereo.portal.spring.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.security.ISecurityContext;
import org.apereo.portal.security.ISecurityContextFactory;
import org.apereo.portal.security.IdentitySwapperManager;
import org.apereo.portal.security.IdentitySwapperManagerImpl;
import org.apereo.portal.security.csrf.PortalCsrfSecurityRequestMatcher;
import org.apereo.portal.security.oauth.IdTokenFactory;
import org.apereo.portal.services.PersonService;
import org.apereo.portal.spring.security.preauth.PortalPreAuthenticatedUserDetailsService;
import org.apereo.portal.url.ReplacedSessionIds;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Requests through the Spring Security filter chain that {@code securityContext.xml} sets up, with
 * the portal's own filter in it and stand-ins for the services that the filter calls.
 */
public class SecurityFilterChainTest {

    private static final String ADMIN = "admin";
    private static final String STUDENT = "student";
    private static final String TOKEN = "a.bearer.token";

    private final IPersonManager personManager = mock(IPersonManager.class);
    private final IdTokenFactory idTokenFactory = mock(IdTokenFactory.class);
    private final PersonService personService = mock(PersonService.class);
    private final IdentitySwapperManager swapper = new IdentitySwapperManagerImpl();
    private GenericXmlApplicationContext context;
    private Filter chain;

    /** What the request after the chain saw. */
    private final AtomicReference<Authentication> seen = new AtomicReference<>();

    @Before
    public void createChain() {
        when(personManager.getPerson(any())).thenAnswer(call -> personOf(call.getArgument(0)));
        context = new GenericXmlApplicationContext();
        context.registerBean(IPersonManager.class, () -> personManager);
        context.registerBean(IdTokenFactory.class, () -> idTokenFactory);
        context.registerBean(PersonService.class, () -> personService);
        context.registerBean(IdentitySwapperManager.class, () -> swapper);
        context.registerBean(ReplacedSessionIds.class, () -> new ReplacedSessionIds());
        context.registerBean(
                org.apereo.portal.services.Authentication.class, SignInByParameter::new);
        context.registerBean(
                ISecurityContextFactory.class, () -> mock(ISecurityContextFactory.class));
        context.registerBean(
                "portalCsrfSecurityRequestMatcher", PortalCsrfSecurityRequestMatcher.class);
        context.registerBean(
                "portalPreAuthenticatedUserDetailsService",
                PortalPreAuthenticatedUserDetailsService.class);
        context.registerBean(
                PropertySourcesPlaceholderConfigurer.class,
                () -> {
                    final PropertySourcesPlaceholderConfigurer placeholders =
                            new PropertySourcesPlaceholderConfigurer();
                    placeholders.setIgnoreUnresolvablePlaceholders(true);
                    return placeholders;
                });
        // Leave out the CAS, CORS and encryption beans of the same file
        context.registerBean(
                "lazyBeans",
                BeanFactoryPostProcessor.class,
                () ->
                        factory -> {
                            for (final String name : factory.getBeanDefinitionNames()) {
                                factory.getBeanDefinition(name).setLazyInit(true);
                            }
                        });
        context.load("classpath:/properties/contexts/securityContext.xml");
        org.springframework.context.annotation.AnnotationConfigUtils
                .registerAnnotationConfigProcessors(context);
        context.refresh();
        chain = context.getBean("springSecurityFilterChain", Filter.class);
    }

    @After
    public void closeContext() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    @Test
    public void theFirstRequestAfterASignInKeepsTheSessionId() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        final String id = session.getId();

        final MockHttpServletRequest page = get("/f/welcome/normal/render.uP", session);
        send(page);

        assertEquals(STUDENT, seen.get().getName());
        assertEquals(id, page.getSession(false).getId());
    }

    @Test
    public void aBearerTokenThatSignsAUserInToASessionChangesTheSessionId() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), null);
        final String id = session.getId();
        final MockHttpServletRequest call = get("/api/v5-1/userinfo", session);
        bearerTokenOf(call, STUDENT);

        send(call);

        assertEquals(STUDENT, seen.get().getName());
        assertNotEquals(id, call.getSession(false).getId());
    }

    private void bearerTokenOf(HttpServletRequest request, String username) {
        final Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn(username);
        @SuppressWarnings("unchecked")
        final Jws<Claims> token = mock(Jws.class);
        when(token.getPayload()).thenReturn(claims);
        when(idTokenFactory.getBearerToken(request)).thenReturn(TOKEN);
        when(idTokenFactory.getUserInfo(request)).thenReturn(token);
        final IPerson person = person(username);
        when(personService.getPerson(username)).thenReturn(person);
    }

    /** Signs in through {@code /Login}, or as a guest without a name, and returns the session. */
    private HttpSession signIn(HttpSession session, String username) throws Exception {
        final MockHttpServletRequest request = get("/Login", session);
        if (username != null) {
            request.addParameter("userName", username);
        }
        send(request);
        return request.getSession(false);
    }

    private static MockHttpServletRequest get(String path, HttpSession session) {
        final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/uPortal" + path);
        request.setContextPath("/uPortal");
        request.setServletPath(path);
        if (session != null) {
            request.setSession(session);
            request.setRequestedSessionId(session.getId());
            request.setRequestedSessionIdValid(!((MockHttpSession) session).isInvalid());
        }
        return request;
    }

    private MockHttpServletResponse send(MockHttpServletRequest request) throws Exception {
        return send(
                request,
                (servletRequest, servletResponse) ->
                        seen.set(SecurityContextHolder.getContext().getAuthentication()));
    }

    private MockHttpServletResponse send(MockHttpServletRequest request, FilterChain portal)
            throws Exception {
        final MockHttpServletResponse response = new MockHttpServletResponse();
        seen.set(null);
        chain.doFilter(request, response, portal);
        return response;
    }

    private static IPerson personOf(HttpServletRequest request) {
        final HttpSession session = request.getSession(false);
        if (session == null) {
            return person("guest");
        }
        IPerson person = (IPerson) session.getAttribute(IPersonManager.PERSON_SESSION_KEY);
        if (person == null) {
            person = person("guest");
            session.setAttribute(IPersonManager.PERSON_SESSION_KEY, person);
        }
        return person;
    }

    private static IPerson person(String username) {
        final AtomicReference<String> name = new AtomicReference<>(username);
        final IPerson person = mock(IPerson.class);
        final ISecurityContext securityContext = mock(ISecurityContext.class);
        when(person.getSecurityContext()).thenReturn(securityContext);
        when(person.getName()).thenAnswer(call -> name.get());
        org.mockito.Mockito.doAnswer(
                        call -> {
                            name.set(call.getArgument(0));
                            return null;
                        })
                .when(person)
                .setUserName(any());
        return person;
    }

    /** Signs in the user that the {@code userName} parameter names. */
    private static final class SignInByParameter extends org.apereo.portal.services.Authentication {
        @Override
        public void authenticate(
                HttpServletRequest request,
                Map<String, String> principals,
                Map<String, String> credentials,
                IPerson person) {
            if (request.getParameter("userName") != null) {
                person.setUserName(request.getParameter("userName"));
            }
        }
    }
}
