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
package org.apereo.portal.portlet.rendering;

import static org.apereo.portal.portlet.rendering.PortletExecutionFixture.TIMEOUT;
import static org.apereo.portal.portlet.rendering.PortletExecutionFixture.waitFor;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.pluto.container.PortletWindow;
import org.apache.pluto.container.om.portlet.ContainerRuntimeOption;
import org.apache.pluto.container.om.portlet.PortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionParameter;
import org.apereo.portal.portlet.om.IPortletEntityId;
import org.apereo.portal.portlet.om.IPortletWindow;
import org.apereo.portal.portlet.om.IPortletWindowId;
import org.apereo.portal.portlet.om.PortletLifecycleState;
import org.apereo.portal.portlets.error.MaintenanceModeException;
import org.apereo.portal.portlets.error.PortletErrorController;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** A portlet that is slow or fails takes its own place on the page, and nothing else. */
public class PortletFailureIsolationTest {

    private PortletExecutionFixture portal;
    private IPortletWindowId news;

    @Before
    public void setUp() throws Exception {
        portal = new PortletExecutionFixture(100);
        when(portal.eventCoordination.getPortletEventQueue(any()))
                .thenReturn(new PortletEventQueue());
        news = portal.portlet("news", (request, response) -> "the news");
    }

    @After
    public void tearDown() throws Exception {
        portal.close();
    }

    @Test
    public void aSlowPortletDoesntHoldBackTheRestOfThePage() throws Exception {
        final CountDownLatch answer = portal.latch();
        final CountDownLatch interrupted = new CountDownLatch(1);
        final IPortletWindowId slow =
                portal.portletThatIsLate(
                        "slow",
                        (request, response) -> {
                            try {
                                return waitFor(answer);
                            } catch (InterruptedException e) {
                                interrupted.countDown();
                                throw e;
                            }
                        });

        final PortletExecutionFixture.Page page = portal.new Page(slow, news);

        // The answer never comes, so the page would wait here for ever without the timeout
        assertEquals("failed: TimeoutException", page.content(slow));
        assertEquals("the news", page.content(news));

        // The portal doesn't need the slow portlet any more, and tells it so
        page.end();
        assertTrue(interrupted.await(PortletExecutionFixture.PATIENCE_SECONDS, TimeUnit.SECONDS));
    }

    @Test
    public void aSlowPortletIsBackOnTheNextPage() throws Exception {
        final CountDownLatch answer = portal.latch();
        final IPortletWindowId slow =
                portal.portletThatIsLate("slow", (request, response) -> waitFor(answer));
        final PortletExecutionFixture.Page page = portal.new Page(slow);
        assertEquals("failed: TimeoutException", page.content(slow));
        page.end();

        answer.countDown();
        portal.bePatient(slow);

        assertEquals("waited", portal.new Page(slow).content(slow));
    }

    /** The theme asks for the title, the count of new items, the link and the content. */
    @Test
    public void aPageWaitsForASlowPortletOnlyOnce() throws Exception {
        final CountDownLatch answer = portal.latch();
        final IPortletWindowId slow =
                portal.portletThatIsLate("slow", (request, response) -> waitFor(answer));
        final int timeout = 5 * TIMEOUT;
        when(portal.definition(slow).getTimeout()).thenReturn(timeout);
        final PortletExecutionFixture.Page page = portal.new Page(slow);
        assertEquals("Title of slow", page.title(slow));

        final long start = System.nanoTime();
        assertEquals(0, portal.manager.getPortletNewItemCount(slow, page.request, page.response));
        assertEquals(
                "/slow", portal.manager.getPortletLink(slow, "/slow", page.request, page.response));
        assertEquals("failed: TimeoutException", page.content(slow));
        final long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);

        assertTrue("Waited " + waited + " ms", waited < 2 * timeout);
    }

    @Test
    public void eachKindOfRequestHasItsOwnTimeout() throws Exception {
        final IPortletDefinition definition = portal.definition(news);
        when(definition.getTimeout()).thenReturn(TIMEOUT);
        when(definition.getActionTimeout()).thenReturn(1);
        when(definition.getEventTimeout()).thenReturn(2);
        when(definition.getRenderTimeout()).thenReturn(3);
        when(definition.getResourceTimeout()).thenReturn(4);

        assertEquals(1, portal.manager.getPortletActionTimeout(news, null));
        assertEquals(2, portal.manager.getPortletEventTimeout(news, null));
        assertEquals(3, portal.manager.getPortletRenderTimeout(news, null));
        assertEquals(4, portal.manager.getPortletResourceTimeout(news, null));

        when(definition.getActionTimeout()).thenReturn(null);
        assertEquals(TIMEOUT, portal.manager.getPortletActionTimeout(news, null));
    }

    @Test
    public void aPortletHasMoreTimeForItsFirstExecutions() throws Exception {
        portal.manager.setExtendedTimeoutExecutions(1);
        portal.manager.setExtendedTimeoutMultiplier(20);

        final int timeout = portal.definition(news).getTimeout();
        assertEquals(20 * timeout, portal.manager.getPortletRenderTimeout(news, null));
        assertEquals("the news", portal.new Page(news).content(news));
        assertEquals("the news", portal.new Page(news).content(news));

        assertEquals(timeout, portal.manager.getPortletRenderTimeout(news, null));
        assertEquals(
                Collections.singletonList(2),
                List.copyOf(portal.manager.getPortletExecutionCounts().values()));
    }

    @Test
    public void aPortletThatFailsToRenderLosesOnlyItsOwnPlace() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            throw new IllegalArgumentException("broken");
                        });

        final PortletExecutionFixture.Page page = portal.new Page(broken, news);

        assertEquals("Title of broken", page.title(broken));
        assertEquals("failed: ExecutionException", page.content(broken));
        assertEquals("Dynamic title", page.title(news));
        assertEquals("the news", page.content(news));
        assertEquals(0, portal.hungWorkers.getHungPortletCountTotal());
    }

    /** A class that is missing from a portlet's WAR gives an Error, not an Exception. */
    @Test
    public void aPortletThatThrowsAnErrorLosesOnlyItsOwnPlace() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            throw new NoClassDefFoundError("broken");
                        });

        final PortletExecutionFixture.Page page = portal.new Page(broken, news);

        assertEquals("failed: ExecutionException", page.content(broken));
        assertEquals("the news", page.content(news));
    }

    @Test
    public void theErrorPortletGetsTheFailedWindowAndTheCause() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            throw new IllegalArgumentException("broken");
                        });
        final AtomicReference<Object> window = new AtomicReference<>();
        final AtomicReference<Exception> cause = new AtomicReference<>();
        portal.script(
                errorWindow(),
                (request, response) -> {
                    window.set(
                            request.getAttribute(
                                    PortletErrorController
                                            .REQUEST_ATTRIBUTE__CURRENT_FAILED_PORTLET_WINDOW_ID));
                    cause.set(
                            (Exception)
                                    request.getAttribute(
                                            PortletErrorController
                                                    .REQUEST_ATTRIBUTE__CURRENT_EXCEPTION_CAUSE));
                    return "sorry";
                });

        final PortletExecutionFixture.Page page = portal.new Page(broken);

        assertEquals("sorry", page.content(broken));
        assertEquals(broken, window.get());
        assertEquals("broken", cause.get().getCause().getMessage());
        // The next portlet on the page must not find them
        assertEquals(
                null,
                page.request.getAttribute(
                        PortletErrorController.REQUEST_ATTRIBUTE__CURRENT_EXCEPTION_CAUSE));
    }

    @Test
    public void aPageSurvivesAnErrorPortletThatFailsToo() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            throw new IllegalArgumentException("broken");
                        });
        portal.script(
                errorWindow(),
                (request, response) -> {
                    throw new IllegalArgumentException("broken too");
                });

        final PortletExecutionFixture.Page page = portal.new Page(broken, news);

        assertEquals(
                "Error Portlet Unavailable. Please contact your portal administrators.",
                page.content(broken));
        assertEquals("the news", page.content(news));
    }

    @Test
    public void aFailedActionShowsInItsPortletOnce() throws Exception {
        final IPortletWindowId form =
                portal.portlet(
                        "form",
                        (request, response) -> {
                            if (request.getParameter("save") != null) {
                                throw new IllegalArgumentException("not saved");
                            }
                            return "the form";
                        });
        final MockHttpServletRequest action = new MockHttpServletRequest();
        action.setParameter("save", "true");

        portal.manager.doPortletAction(form, action, new MockHttpServletResponse());

        // The browser is sent to the page after an action, in the same session
        assertEquals("failed: ExecutionException", nextPage(action, form));
        assertEquals("the form", nextPage(action, form));
    }

    @Test
    public void aSlowActionShowsInItsPortletAndNotInOthers() throws Exception {
        final CountDownLatch answer = portal.latch();
        final IPortletWindowId form =
                portal.portletThatIsLate("form", (request, response) -> waitFor(answer));
        final MockHttpServletRequest action = new MockHttpServletRequest();

        portal.manager.doPortletAction(form, action, new MockHttpServletResponse());

        assertEquals("the news", nextPage(action, news));
        assertEquals("failed: TimeoutException", nextPage(action, form));
    }

    @Test
    public void aFailedResourceIs503() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            throw new IllegalArgumentException("a detail for the log");
                        });
        final MockHttpServletResponse response = new MockHttpServletResponse();

        portal.manager.doPortletServeResource(broken, new MockHttpServletRequest(), response);

        assertEquals(503, response.getStatus());
        assertEquals("resource unavailable", response.getErrorMessage());
    }

    @Test
    public void aSlowResourceIs503() throws Exception {
        final CountDownLatch answer = portal.latch();
        final IPortletWindowId slow =
                portal.portletThatIsLate("slow", (request, response) -> waitFor(answer));
        final MockHttpServletResponse response = new MockHttpServletResponse();

        portal.manager.doPortletServeResource(slow, new MockHttpServletRequest(), response);

        assertEquals(503, response.getStatus());
    }

    @Test
    public void aResourceThatFailsHalfwayKeepsWhatItSent() throws Exception {
        final IPortletWindowId broken =
                portal.portlet(
                        "broken",
                        (request, response) -> {
                            response.getWriter().write("half");
                            response.flushBuffer();
                            throw new IllegalArgumentException("broken");
                        });
        final MockHttpServletResponse response = new MockHttpServletResponse();

        portal.manager.doPortletServeResource(broken, new MockHttpServletRequest(), response);

        assertEquals(200, response.getStatus());
        assertEquals("half", response.getContentAsString());
    }

    @Test
    public void aPortletInMaintenanceIsntAsked() throws Exception {
        final AtomicBoolean asked = new AtomicBoolean();
        final IPortletWindowId closed =
                portal.portlet(
                        "closed",
                        (request, response) -> {
                            asked.set(true);
                            return "open";
                        });
        final IPortletDefinition definition = portal.definition(closed);
        when(definition.getLifecycleState()).thenReturn(PortletLifecycleState.MAINTENANCE);
        final AtomicReference<IPortletDefinitionParameter> parameter = new AtomicReference<>();
        when(definition.getParameter(
                        PortletLifecycleState.CUSTOM_MAINTENANCE_MESSAGE_PARAMETER_NAME))
                .thenAnswer(invocation -> parameter.get());
        final AtomicReference<String> message = new AtomicReference<>();
        portal.script(
                errorWindow(),
                (request, response) -> {
                    message.set(
                            ((MaintenanceModeException)
                                            request.getAttribute(
                                                    PortletErrorController
                                                            .REQUEST_ATTRIBUTE__CURRENT_EXCEPTION_CAUSE))
                                    .getCustomMaintenanceMessage());
                    return "in maintenance";
                });

        assertEquals("in maintenance", portal.new Page(closed).content(closed));
        assertEquals(null, message.get());

        final IPortletDefinitionParameter custom = mock(IPortletDefinitionParameter.class);
        when(custom.getValue()).thenReturn("Back at noon");
        parameter.set(custom);

        assertEquals("in maintenance", portal.new Page(closed).content(closed));
        assertEquals("Back at noon", message.get());
        assertFalse(asked.get());
    }

    @Test
    public void aFailedHeaderIsLeftOut() throws Exception {
        writesHeaders(news);
        doThrow(new IllegalArgumentException("broken"))
                .when(portal.renderer)
                .doRenderHeader(eq(news), any(), any(), any());

        final PortletExecutionFixture.Page page = portal.new Page(news);
        portal.manager.startPortletHeaderRender(news, page.request, page.response);

        assertEquals("", portal.manager.getPortletHeadOutput(news, page.request, page.response));
        assertEquals("the news", page.content(news));
    }

    @Test
    public void onlyAPortletThatAsksForItRendersAHeader() throws Exception {
        final IPortletWindow window = portal.windowRegistry.getPortletWindow(null, news);
        final PortletWindow plutoWindow = mock(PortletWindow.class);
        when(plutoWindow.getPortletDefinition()).thenReturn(mock(PortletDefinition.class));
        when(window.getPlutoPortletWindow()).thenReturn(plutoWindow);
        final PortletExecutionFixture.Page page = portal.new Page();

        portal.manager.startPortletHeaderRender(news, page.request, page.response);

        assertFalse(
                portal.manager.isPortletRenderHeaderRequested(news, page.request, page.response));
        assertEquals("", portal.manager.getPortletHeadOutput(news, page.request, page.response));
        verify(portal.renderer, never()).doRenderHeader(any(), any(), any(), any());
    }

    private void writesHeaders(IPortletWindowId windowId) {
        final ContainerRuntimeOption option = mock(ContainerRuntimeOption.class);
        when(option.getValues()).thenReturn(Collections.singletonList("true"));
        final PortletDefinition descriptor = mock(PortletDefinition.class);
        when(descriptor.getContainerRuntimeOption(
                        PortletExecutionManager.PORTLET_RENDER_HEADERS_OPTION))
                .thenReturn(option);
        final PortletWindow plutoWindow = mock(PortletWindow.class);
        when(plutoWindow.getPortletDefinition()).thenReturn(descriptor);
        final IPortletWindow window = portal.windowRegistry.getPortletWindow(null, windowId);
        when(window.getPlutoPortletWindow()).thenReturn(plutoWindow);
    }

    private IPortletWindowId errorWindow() {
        return portal.windowRegistry
                .getOrCreateDefaultPortletWindow(null, mock(IPortletEntityId.class))
                .getPortletWindowId();
    }

    /** The content of the portlet on the user's next page. */
    private String nextPage(MockHttpServletRequest previous, IPortletWindowId windowId)
            throws Exception {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(previous.getSession());
        return portal.manager.getPortletOutput(windowId, request, new MockHttpServletResponse());
    }
}
