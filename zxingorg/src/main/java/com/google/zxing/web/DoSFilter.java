/*
 * Copyright 2015 ZXing authors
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

import com.google.common.base.Preconditions;
import com.google.common.net.InetAddresses;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Timer;
import java.util.concurrent.TimeUnit;

/**
 * A simplistic {@link Filter} that rejects requests from hosts that are sending too many
 * requests in too short a time.
 *
 * <p>By default, only {@link HttpServletRequest#getRemoteAddr()} is tracked, which works directly
 * or behind a servlet container proxy mechanism such as Tomcat's {@code RemoteIpValve}. To honor
 * {@code X-Forwarded-For} directly in this filter, configure a comma-separated list of proxy IP
 * addresses in the {@code trustedProxies} filter (or servlet context) init parameter.</p>
 *
 * @author Sean Owen
 */
public abstract class DoSFilter implements Filter {

  private Timer timer;
  private DoSTracker sourceAddrTracker;
  private Set<String> trustedProxies = Collections.emptySet();

  @Override
  public void init(FilterConfig filterConfig) {
    int maxAccessPerTime = Integer.parseInt(filterConfig.getInitParameter("maxAccessPerTime"));
    Preconditions.checkArgument(maxAccessPerTime > 0);

    int accessTimeSec = Integer.parseInt(filterConfig.getInitParameter("accessTimeSec"));
    Preconditions.checkArgument(accessTimeSec > 0);
    long accessTimeMS = TimeUnit.MILLISECONDS.convert(accessTimeSec, TimeUnit.SECONDS);

    String maxEntriesValue = filterConfig.getInitParameter("maxEntries");
    int maxEntries = Integer.MAX_VALUE;
    if (maxEntriesValue != null) {
      maxEntries = Integer.parseInt(maxEntriesValue);
      Preconditions.checkArgument(maxEntries > 0);
    }

    String maxLoadValue = filterConfig.getInitParameter("maxLoad");
    Double maxLoad = null;
    if (maxLoadValue != null) {
      maxLoad = Double.valueOf(maxLoadValue);
      Preconditions.checkArgument(maxLoad > 0.0);
    }

    String trustedProxiesValue = filterConfig.getInitParameter("trustedProxies");
    if (trustedProxiesValue == null && filterConfig.getServletContext() != null) {
      trustedProxiesValue = filterConfig.getServletContext().getInitParameter("trustedProxies");
    }
    trustedProxies = parseTrustedProxies(trustedProxiesValue);

    String name = getClass().getSimpleName();
    timer = new Timer(name);
    sourceAddrTracker = new DoSTracker(timer, name, maxAccessPerTime, accessTimeMS, maxEntries, maxLoad);
  }

  @Override
  public void doFilter(ServletRequest request,
                       ServletResponse response,
                       FilterChain chain) throws IOException, ServletException {
    if (isBanned((HttpServletRequest) request)) {
      HttpServletResponse servletResponse = (HttpServletResponse) response;
      // Send very short response as requests may be very frequent
      servletResponse.setStatus(429); // 429 = Too Many Requests from RFC 6585
      servletResponse.getWriter().write("Forbidden");
    } else {
      chain.doFilter(request, response);
    }
  }

  private boolean isBanned(HttpServletRequest request) {
    return sourceAddrTracker.isBanned(resolveClientAddress(request));
  }

  private String resolveClientAddress(HttpServletRequest request) {
    String remoteAddr = request.getRemoteAddr();
    if (remoteAddr == null) {
      return null;
    }
    String trimmedRemoteAddr = remoteAddr.trim();
    if (trimmedRemoteAddr.isEmpty()) {
      return null;
    }
    String canonicalRemoteAddr = canonicalizeAddress(trimmedRemoteAddr);
    if (canonicalRemoteAddr == null) {
      // Non-IP remoteAddr from container: track directly and never trust X-Forwarded-For.
      return trimmedRemoteAddr;
    }
    if (!trustedProxies.contains(canonicalRemoteAddr)) {
      return canonicalRemoteAddr;
    }
    return resolveForwardedClientAddress(request, canonicalRemoteAddr);
  }

  private String resolveForwardedClientAddress(HttpServletRequest request, String fallbackAddr) {
    Enumeration<String> headerValues = request.getHeaders("X-Forwarded-For");
    if (headerValues == null) {
      return fallbackAddr;
    }
    List<String> values = Collections.list(headerValues);
    if (values.isEmpty()) {
      return fallbackAddr;
    }
    String resolved = fallbackAddr;
    // Walk X-Forwarded-For right-to-left across headers and comma-separated entries,
    // skipping trusted proxies and returning the first untrusted IP. Stop on any invalid
    // entry so spoofed values further left are never trusted.
    for (int i = values.size() - 1; i >= 0; i--) {
      String header = values.get(i);
      if (header == null) {
        return resolved;
      }
      int end = header.length();
      while (true) {
        int comma = header.lastIndexOf(',', end - 1);
        String entry = header.substring(comma + 1, end);
        String canonical = canonicalizeAddress(entry);
        if (canonical == null) {
          return resolved;
        }
        if (!trustedProxies.contains(canonical)) {
          return canonical;
        }
        resolved = canonical;
        if (comma < 0) {
          break;
        }
        end = comma;
      }
    }
    return resolved;
  }

  private static Set<String> parseTrustedProxies(String value) {
    if (value == null || value.trim().isEmpty()) {
      return Collections.emptySet();
    }
    Set<String> proxies = new HashSet<>();
    for (String entry : value.split(",")) {
      String trimmed = entry.trim();
      if (!trimmed.isEmpty()) {
        String canonical = canonicalizeAddress(trimmed);
        Preconditions.checkArgument(canonical != null, "Invalid trusted proxy address: %s", trimmed);
        proxies.add(canonical);
      }
    }
    return Collections.unmodifiableSet(proxies);
  }

  private static String canonicalizeAddress(String address) {
    if (address == null) {
      return null;
    }
    String trimmed = address.trim();
    // Reject IPv6 zone/scope IDs so InetAddresses.forString cannot throw or query local interfaces.
    if (trimmed.indexOf('%') >= 0 || !InetAddresses.isInetAddress(trimmed)) {
      return null;
    }
    return InetAddresses.toAddrString(InetAddresses.forString(trimmed));
  }

  @Override
  public void destroy() {
    if (timer != null) {
      timer.cancel();
    }
  }

}
