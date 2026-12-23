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

import static java.util.stream.Collectors.toList;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.portlet.PortletRequest;
import javax.portlet.PortletSession;
import javax.servlet.DispatcherType;
import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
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
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.FilterSecurityInterceptor;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

/**
 * Requests through the Spring Security filter chain that {@code securityContext.xml} sets up, with
 * the portal's own filter in it and stand-ins for the services that the filter calls.
 */
public class SecurityFilterChainTest {

    private static final String ADMIN = "admin";
    private static final String STUDENT = "student";
    private static final String TOKEN = "a.bearer.token";
    private static final String CSRF_TOKEN_KEY =
            HttpSessionCsrfTokenRepository.class.getName() + ".CSRF_TOKEN";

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
        // As singletons, because Spring would inject the real dependencies into a mock it creates
        singleton(personManager);
        singleton(idTokenFactory);
        singleton(personService);
        context.registerBean(IdentitySwapperManager.class, () -> swapper);
        final IAuthorizationPrincipal allowed = mock(IAuthorizationPrincipal.class);
        when(allowed.hasPermission(any(), any(), any())).thenReturn(true);
        final IAuthorizationService authorization = mock(IAuthorizationService.class);
        when(authorization.newPrincipal(any(), any())).thenReturn(allowed);
        singleton(authorization);
        context.registerBean(ReplacedSessionIds.class, () -> new ReplacedSessionIds());
        singleton(new SignInByParameter());
        singleton(mock(ISecurityContextFactory.class));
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

    private void singleton(Object mock) {
        context.getBeanFactory().registerSingleton(mock.getClass().getName(), mock);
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
        signInByBearerToken(STUDENT);

        send(call);

        assertEquals(STUDENT, seen.get().getName());
        assertNotEquals(id, call.getSession(false).getId());
    }

    @Test
    public void theSignedInUserIsInTheSessionBeforeTheResponseIsWritten() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);

        send(
                get("/f/welcome/normal/render.uP", session),
                (request, response) -> assertEquals(STUDENT, savedIn(session).getName()));

        assertSame(savedIn(session), seenBy(get("/api/session.json", session)));
    }

    /** Nothing but the code that authenticates a user writes to the session. */
    @Test
    public void aContextChangedByAPortletIsNotSaved() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);

        send(
                get("/f/welcome/normal/render.uP", session),
                (request, response) -> {
                    SecurityContextHolder.setContext(SecurityContextHolder.createEmptyContext());
                    ((HttpServletResponse) response).sendRedirect("/uPortal/");
                });

        assertEquals(STUDENT, savedIn(session).getName());
    }

    /** The swapped session keeps the administrator's authentication, and the return restores it. */
    @Test
    public void aReturnFromASwappedIdentityRestoresTheOriginalAuthentication() throws Exception {
        final HttpSession adminSession = signIn(new MockHttpSession(), ADMIN);
        final Authentication admin = seenBy(get("/f/welcome/normal/render.uP", adminSession));
        targetOfSwap(adminSession, STUDENT);

        final HttpSession swapped = signIn(adminSession, null);
        assertEquals(STUDENT, seenBy(get("/f/welcome/normal/render.uP", swapped)).getName());
        assertSame(admin, swapper.getOriginalAuthentication(swapped));

        send(get("/Logout", swapped));
        assertNull("The swapped identity is still in the session", savedIn(swapped));
        final HttpSession restored = signIn(swapped, null);

        assertSame(admin, savedIn(restored));
        assertSame(admin, seenBy(get("/f/welcome/normal/render.uP", restored)));
    }

    @Test
    public void aRequestThatNeedsNoCsrfTokenDoesNotReadItFromTheSession() throws Exception {
        final AtomicInteger reads = new AtomicInteger();

        send(get("/api/session.json", sessionThatCounts(reads, CSRF_TOKEN_KEY)));

        assertEquals("reads of the token", 0, reads.get());
    }

    @Test
    public void theSecurityHeadersKeepTheirValues() throws Exception {
        final MockHttpServletResponse response = send(get("/index.jsp", null));

        assertEquals("1; mode=block", response.getHeader("X-XSS-Protection"));
        assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        assertEquals("DENY", response.getHeader("X-Frame-Options"));
        assertEquals(
                "no-cache, no-store, max-age=0, must-revalidate",
                response.getHeader("Cache-Control"));
    }

    /** As in Spring Security 6, in place of the deprecated FilterSecurityInterceptor. */
    @Test
    public void authorizationFilterLetsEveryRequestThrough() throws Exception {
        final List<Class<?>> filters =
                ((FilterChainProxy) chain)
                        .getFilters("/").stream().map(Object::getClass).collect(toList());
        assertTrue(filters.toString(), filters.contains(AuthorizationFilter.class));
        assertFalse(filters.toString(), filters.contains(FilterSecurityInterceptor.class));

        assertEquals("without a session", 200, send(get("/index.jsp", null)).getStatus());
        for (final DispatcherType type : DispatcherType.values()) {
            final MockHttpServletRequest request = get("/f/welcome/normal/render.uP", null);
            request.setDispatcherType(type);
            assertEquals(type.name(), 200, send(request).getStatus());
        }
    }

    @Test
    public void aRequestDoesNotLookForARequestKeptBeforeASignIn() throws Exception {
        final AtomicInteger reads = new AtomicInteger();

        send(get("/api/session.json", sessionThatCounts(reads, "SPRING_SECURITY_SAVED_REQUEST")));

        assertEquals("reads of the kept request", 0, reads.get());
    }

    private static HttpSession sessionThatCounts(AtomicInteger reads, String attribute) {
        return new MockHttpSession() {
            @Override
            public Object getAttribute(String name) {
                if (name.equals(attribute)) {
                    reads.incrementAndGet();
                }
                return super.getAttribute(name);
            }
        };
    }

    @Test
    public void aProtectedRequestNeedsTheTokenOfItsSession() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        final String token = tokenOnAPageOf(session);

        assertEquals(200, post(session, token));
        assertEquals(403, post(session, null));
        assertEquals(403, post(session, tokenOnAPageOf(signIn(new MockHttpSession(), ADMIN))));
    }

    /** Hides the token from an attack on the size of compressed pages (BREACH). */
    @Test
    public void theTokenHasAnotherTextOnEachPageAndEachTextIsAccepted() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        final String first = tokenOnAPageOf(session);
        final String second = tokenOnAPageOf(session);

        assertNotEquals(first, second);
        assertEquals(200, post(session, first));
        assertEquals(200, post(session, second));
        assertEquals(200, post(session, first));
    }

    @Test
    public void theTokenAsTheSessionHasItIsRefused() throws Exception {
        final HttpSession session = signIn(new MockHttpSession(), STUDENT);
        tokenOnAPageOf(session);

        final CsrfToken inTheSession = (CsrfToken) session.getAttribute(CSRF_TOKEN_KEY);
        assertEquals(403, post(session, inTheSession.getToken()));
    }

    /** The token as a page of the session has it. */
    private String tokenOnAPageOf(HttpSession session) throws Exception {
        final AtomicReference<String> token = new AtomicReference<>();
        send(
                get("/f/welcome/normal/render.uP", session),
                (request, response) ->
                        token.set(((CsrfToken) request.getAttribute("_csrf")).getToken()));
        return token.get();
    }

    private int post(HttpSession session, String token) throws Exception {
        final MockHttpServletRequest request = get("/api/favorites", session);
        request.setMethod("POST");
        if (token != null) {
            request.addHeader("X-CSRF-TOKEN", token);
        }
        return send(request).getStatus();
    }

    private void targetOfSwap(HttpSession session, String username) {
        final PortletRequest portletRequest = mock(PortletRequest.class);
        final PortletSession portletSession = mock(PortletSession.class);
        when(portletRequest.getPortletSession()).thenReturn(portletSession);
        doAnswer(
                        call -> {
                            session.setAttribute(call.getArgument(0), call.getArgument(1));
                            return null;
                        })
                .when(portletSession)
                .setAttribute(any(), any(), anyInt());
        swapper.impersonateUser(portletRequest, ADMIN, username);
    }

    private static Authentication savedIn(HttpSession session) {
        final SecurityContext saved =
                (SecurityContext)
                        session.getAttribute(
                                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        return saved == null ? null : saved.getAuthentication();
    }

    private Authentication seenBy(MockHttpServletRequest request) throws Exception {
        send(request);
        return seen.get();
    }

    private void signInByBearerToken(String username) {
        final Claims claims = mock(Claims.class);
        when(claims.getSubject()).thenReturn(username);
        @SuppressWarnings("unchecked")
        final Jws<Claims> token = mock(Jws.class);
        when(token.getPayload()).thenReturn(claims);
        when(idTokenFactory.getBearerToken(any())).thenReturn(TOKEN);
        when(idTokenFactory.getUserInfo(any())).thenReturn(token);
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
        doAnswer(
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
