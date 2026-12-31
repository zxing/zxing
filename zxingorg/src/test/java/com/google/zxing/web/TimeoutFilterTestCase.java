/*
 * Copyright 2022 ZXing authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.zxing.web;

import com.google.common.net.MediaType;
import org.junit.Assert;
import org.junit.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.GenericServlet;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests {@link TimeoutFilter}.
 */
public final class TimeoutFilterTestCase extends Assert {

  @Test
  public void testTimeout() throws Exception {
    MockFilterConfig config = new MockFilterConfig();
    config.addInitParameter("timeoutSec", "1");
    Filter filter = new TimeoutFilter();
    filter.init(config);

    FilterChain chain = new MockFilterChain(new GenericServlet() {
      @Override
      public void service(ServletRequest req, ServletResponse res) {
        try {
          Thread.sleep(2000);
        } catch (InterruptedException e) {
          // continue
        }
      }
    });
    HttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(new MockHttpServletRequest(), response, chain);
    filter.destroy();
    assertEquals(HttpServletResponse.SC_REQUEST_TIMEOUT, response.getStatus());
  }

  @Test
  public void testTimedOutWorkerCannotOverwriteResponse() throws Exception {
    MockFilterConfig config = new MockFilterConfig();
    config.addInitParameter("timeoutSec", "1");
    config.addInitParameter("maxConcurrent", "2");
    Filter filter = new TimeoutFilter();
    filter.init(config);

    CountDownLatch allowWrite = new CountDownLatch(1);
    CountDownLatch writeDone = new CountDownLatch(1);
    AtomicReference<Throwable> workerError = new AtomicReference<>();

    FilterChain chain = new MockFilterChain(new GenericServlet() {
      @Override
      public void service(ServletRequest req, ServletResponse res) throws IOException {
        try {
          while (allowWrite.getCount() > 0) {
            try {
              allowWrite.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
              // Keep waiting uninterruptibly so the late write executes after timeout
            }
          }
        } finally {
          Thread.interrupted();
        }
        try {
          ((HttpServletResponse) res).setStatus(HttpServletResponse.SC_OK);
          res.getOutputStream().write("late".getBytes());
        } catch (Throwable t) {
          workerError.set(t);
        } finally {
          writeDone.countDown();
        }
      }
    });

    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(new MockHttpServletRequest(), response, chain);
    allowWrite.countDown();
    assertTrue(writeDone.await(5, TimeUnit.SECONDS));
    filter.destroy();

    assertNull(workerError.get());
    assertEquals(HttpServletResponse.SC_REQUEST_TIMEOUT, response.getStatus());
    assertEquals(MediaType.PLAIN_TEXT_UTF_8.toString(), response.getContentType());
    assertEquals("Request took too long", response.getContentAsString());
  }

  @Test
  public void testTimedOutWorkerCannotMutateRequest() throws Exception {
    MockFilterConfig config = new MockFilterConfig();
    config.addInitParameter("timeoutSec", "1");
    config.addInitParameter("maxConcurrent", "2");
    Filter filter = new TimeoutFilter();
    filter.init(config);

    CountDownLatch allowLateAccess = new CountDownLatch(1);
    CountDownLatch lateAccessDone = new CountDownLatch(1);
    AtomicReference<Throwable> workerError = new AtomicReference<>();
    AtomicReference<Object> lateParam = new AtomicReference<>("unset");

    FilterChain chain = new MockFilterChain(new GenericServlet() {
      @Override
      public void service(ServletRequest req, ServletResponse res) throws IOException, ServletException {
        RequestDispatcher preObtained = req.getRequestDispatcher("response.jspx");
        try {
          while (allowLateAccess.getCount() > 0) {
            try {
              allowLateAccess.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
              // Keep waiting uninterruptibly so late access executes after timeout
            }
          }
        } finally {
          Thread.interrupted();
        }
        try {
          req.setAttribute("title", "Late Error");
          req.removeAttribute("existing");
          lateParam.set(req.getParameter("u"));
          preObtained.forward(req, res);
          req.getRequestDispatcher("decoderesult.jspx").forward(req, res);
        } catch (Throwable t) {
          workerError.set(t);
        } finally {
          lateAccessDone.countDown();
        }
      }
    });

    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setParameter("u", "http://example.com/qr.png");
    request.setAttribute("existing", "keep");
    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, chain);
    allowLateAccess.countDown();
    assertTrue(lateAccessDone.await(5, TimeUnit.SECONDS));
    filter.destroy();

    assertNull(workerError.get());
    assertNull(request.getAttribute("title"));
    assertEquals("keep", request.getAttribute("existing"));
    assertNull(lateParam.get());
    assertNull(response.getForwardedUrl());
    assertEquals(HttpServletResponse.SC_REQUEST_TIMEOUT, response.getStatus());
  }

  @Test
  public void testTimeoutResetsBufferAndSetsContentType() throws Exception {
    MockFilterConfig config = new MockFilterConfig();
    config.addInitParameter("timeoutSec", "1");
    config.addInitParameter("maxConcurrent", "2");
    Filter filter = new TimeoutFilter();
    filter.init(config);

    FilterChain chain = new MockFilterChain(new GenericServlet() {
      @Override
      public void service(ServletRequest req, ServletResponse res) throws IOException {
        res.setContentType("text/html");
        res.getOutputStream().write("partial".getBytes(StandardCharsets.UTF_8));
        try {
          Thread.sleep(2000);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      }
    });

    MockHttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(new MockHttpServletRequest(), response, chain);
    filter.destroy();

    assertEquals(HttpServletResponse.SC_REQUEST_TIMEOUT, response.getStatus());
    assertEquals(MediaType.PLAIN_TEXT_UTF_8.toString(), response.getContentType());
    assertEquals("Request took too long", response.getContentAsString());
  }

  @Test
  public void testRejectsWhenPoolFull() throws Exception {
    MockFilterConfig config = new MockFilterConfig();
    config.addInitParameter("timeoutSec", "5");
    config.addInitParameter("maxConcurrent", "1");
    Filter filter = new TimeoutFilter();
    filter.init(config);

    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread first = new Thread(() -> {
      try {
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(),
            new MockFilterChain(new GenericServlet() {
              @Override
              public void service(ServletRequest req, ServletResponse res) {
                started.countDown();
                try {
                  release.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                  Thread.currentThread().interrupt();
                }
              }
            }));
      } catch (Exception ignored) {
        // ignored
      }
    });
    first.start();
    try {
      assertTrue(started.await(5, TimeUnit.SECONDS));
      MockHttpServletResponse secondResponse = new MockHttpServletResponse();
      filter.doFilter(new MockHttpServletRequest(), secondResponse, new MockFilterChain());
      assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, secondResponse.getStatus());
    } finally {
      release.countDown();
      first.join(5000);
      filter.destroy();
    }
  }

}
