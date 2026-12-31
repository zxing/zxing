/*
 * Copyright 2018 ZXing authors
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

import org.junit.Assert;
import org.junit.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.Filter;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Tests {@link DoSFilter} implementations.
 */
public final class DoSFilterTestCase extends Assert {

  private static final int MAX_ACCESS_PER_TIME = 10;

  @Test
  public void testRedirect() throws Exception {
    for (DoSFilter filter : Arrays.asList(new ChartDoSFilter(), new DecodeDoSFilter())) {
      initFilter(filter);
      try {
        for (int i = 0; i < MAX_ACCESS_PER_TIME; i++) {
          testRequest(filter, "1.2.3.4", null, HttpServletResponse.SC_OK);
        }
        testRequest(filter, "1.2.3.4", null, 429);
      } finally {
        filter.destroy();
      }
    }
  }

  @Test
  public void testNoRemoteHost() throws Exception {
    Filter filter = new DecodeDoSFilter();
    initFilter(filter);
    try {
      testRequest(filter, null, null, 429);
      testRequest(filter, null, "1.1.1.1", 429);
    } finally {
      filter.destroy();
    }
  }

  @Test
  public void testUntrustedForwardedForIgnored() throws Exception {
    Filter filter = new DecodeDoSFilter();
    initFilter(filter);
    try {
      // Unbanned attackers spoofing X-Forwarded-For must not ban a victim IP
      for (int i = 0; i < MAX_ACCESS_PER_TIME + 2; i++) {
        testRequest(filter, "1.2.3." + i, "9.9.9.9", HttpServletResponse.SC_OK);
      }
      testRequest(filter, "9.9.9.9", null, HttpServletResponse.SC_OK);

      // Matching remoteAddr and X-Forwarded-For must not be double-counted
      for (int i = 0; i < MAX_ACCESS_PER_TIME; i++) {
        testRequest(filter, "5.6.7.8", "5.6.7.8", HttpServletResponse.SC_OK);
      }
      testRequest(filter, "5.6.7.8", "5.6.7.8", 429);

      // Invalid X-Forwarded-For values are ignored
      testRequest(filter, "8.8.8.8", "not-an-ip", HttpServletResponse.SC_OK);
      testRequest(filter, "8.8.8.8", "fe80::1%eth0", HttpServletResponse.SC_OK);
    } finally {
      filter.destroy();
    }
  }

  @Test
  public void testTrustedProxy() throws Exception {
    Filter filter = new DecodeDoSFilter();
    initFilter(filter, "10.0.0.1, 10.0.0.2");
    try {
      // Aggregate traffic from distinct clients behind a trusted proxy must not ban the proxy
      for (int i = 0; i < MAX_ACCESS_PER_TIME * 2; i++) {
        testRequest(filter, "10.0.0.1", "1.1.1." + i, HttpServletResponse.SC_OK);
      }

      // Walk right-to-left skipping trusted proxies; spoofed leftmost IPs must not ban a victim
      for (int i = 0; i < MAX_ACCESS_PER_TIME; i++) {
        if (i % 2 == 0) {
          testRequest(filter, "10.0.0.1", "9.9.9.9, 2.2.2.2, 10.0.0.2", HttpServletResponse.SC_OK);
        } else {
          // Also verify multiple X-Forwarded-For header lines are walked right-to-left
          testRequest(filter, "10.0.0.1", HttpServletResponse.SC_OK, "9.9.9.9", "2.2.2.2, 10.0.0.2");
        }
      }
      testRequest(filter, "10.0.0.1", "7.7.7.7, 2.2.2.2, 10.0.0.2", 429);
      testRequest(filter, "10.0.0.1", "9.9.9.9", HttpServletResponse.SC_OK);

      // Unparseable rightmost X-Forwarded-For entry stops walking rather than trusting leftward entries
      for (int i = 0; i < MAX_ACCESS_PER_TIME; i++) {
        testRequest(filter, "10.0.0.1", "9.9.9.9, not-an-ip", HttpServletResponse.SC_OK);
      }
      testRequest(filter, "10.0.0.1", "9.9.9.9", HttpServletResponse.SC_OK);
    } finally {
      filter.destroy();
    }
  }

  @Test
  public void testIPv6Canonicalization() throws Exception {
    Filter filter = new DecodeDoSFilter();
    initFilter(filter, "::1");
    try {
      // Direct remoteAddr is canonicalized consistently across IPv6 forms
      for (int i = 0; i < MAX_ACCESS_PER_TIME; i++) {
        String addr = (i % 2 == 0) ? "2001:0db8:0000:0000:0000:0000:0000:0001" : "2001:db8::1";
        testRequest(filter, addr, null, HttpServletResponse.SC_OK);
      }
      testRequest(filter, "2001:DB8::1", null, 429);

      // Trusted proxy IPv6 matching and uniform canonicalization between direct and forwarded paths
      for (int i = 0; i < MAX_ACCESS_PER_TIME; i++) {
        if (i % 2 == 0) {
          testRequest(filter, "0:0:0:0:0:0:0:1", "2001:0db8:0000:0000:0000:0000:0000:0002",
              HttpServletResponse.SC_OK);
        } else {
          testRequest(filter, "2001:DB8::2", null, HttpServletResponse.SC_OK);
        }
      }
      testRequest(filter, "::1", "2001:db8::2", 429);
    } finally {
      filter.destroy();
    }
  }

  @Test
  public void testChartDoSFilterCoversAllServletMappings() {
    Set<String> servletMappings = new HashSet<>(Arrays.asList(
        ChartServlet.class.getAnnotation(WebServlet.class).value()));
    Set<String> filterMappings = new HashSet<>(Arrays.asList(
        ChartDoSFilter.class.getAnnotation(WebFilter.class).urlPatterns()));
    assertEquals(servletMappings, filterMappings);
  }

  private static void initFilter(Filter filter) throws ServletException {
    initFilter(filter, null);
  }

  private static void initFilter(Filter filter, String trustedProxies) throws ServletException {
    MockFilterConfig config = new MockFilterConfig();
    config.addInitParameter("maxAccessPerTime", Integer.toString(MAX_ACCESS_PER_TIME));
    config.addInitParameter("accessTimeSec", "60");
    config.addInitParameter("maxEntries", "100");
    if (trustedProxies != null) {
      config.addInitParameter("trustedProxies", trustedProxies);
    }
    filter.init(config);
  }

  private static void testRequest(Filter filter, String host, String proxy, int expectedStatus)
      throws IOException, ServletException {
    if (proxy == null) {
      testRequest(filter, host, expectedStatus);
    } else {
      testRequest(filter, host, expectedStatus, proxy);
    }
  }

  private static void testRequest(Filter filter, String host, int expectedStatus, String... forwardedForHeaders)
      throws IOException, ServletException {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setRequestURI("/");
    request.setRemoteAddr(host);
    for (String header : forwardedForHeaders) {
      request.addHeader("X-Forwarded-For", header);
    }
    HttpServletResponse response = new MockHttpServletResponse();
    filter.doFilter(request, response, new MockFilterChain());
    assertEquals(expectedStatus, response.getStatus());
  }

}
