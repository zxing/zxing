/*
 * Copyright 2020 ZXing authors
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Timer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

/**
 * Tests {@link DecodeServlet}.
 */
public final class DecodeServletTestCase extends Assert {

  private static final String IMAGE_DATA_URI =
      "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAACEAAAAhAQAAAAB/n//CAAAAkklEQVR42mP4DwQNDJjkB4" +
      "E77A0M369N/d7A8CV6rjiQjPMFkWG1QPL7RVGg%2BAfREKCa/5/vA9V/nFSQ3sDwb7/KdiDJqX4dSH4pXN/A8DfyDVD2" +
      "988HQPUfPVaqA0XKz%2BgD9bIk1AP1fgwvB7KlS9VBdqXbA82PT9AH2fiaH2SXGdDM71fDgeIfhIvKsbkTTAIAKYVr0N" +
      "z5IloAAAAASUVORK5CYII=";

  @Test
  public void testDataURI() throws Exception {
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");

    DecodeServlet servlet = new DecodeServlet();
    servlet.init(config);

    MockHttpServletRequest request = new MockHttpServletRequest();
    Map<String, String> params = new HashMap<>();
    params.put("u", IMAGE_DATA_URI);
    params.put("full", "false");
    request.setParameters(params);

    MockHttpServletResponse response = new MockHttpServletResponse();

    servlet.doGet(request, response);

    assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    assertEquals(MediaType.PLAIN_TEXT_UTF_8.toString(), response.getContentType());
    assertEquals("--error-correction_level\n", response.getContentAsString());

    // Case-insensitive MIME/BASE64 is accepted; missing ';' before base64, is rejected
    MockHttpServletRequest upperRequest = new MockHttpServletRequest();
    upperRequest.setParameter("u", IMAGE_DATA_URI.replace("data:image/png;base64,", "DATA:IMAGE/PNG;BASE64,"));
    upperRequest.setParameter("full", "false");
    MockHttpServletResponse upperResponse = new MockHttpServletResponse();
    servlet.doGet(upperRequest, upperResponse);
    assertEquals(HttpServletResponse.SC_OK, upperResponse.getStatus());
    assertEquals("--error-correction_level\n", upperResponse.getContentAsString());

    MockHttpServletRequest badTokenRequest = new MockHttpServletRequest();
    badTokenRequest.setParameter("u", "data:image/x-base64,AAAA");
    MockHttpServletResponse badTokenResponse = new MockHttpServletResponse();
    servlet.doGet(badTokenRequest, badTokenResponse);
    assertEquals(HttpServletResponse.SC_BAD_REQUEST, badTokenResponse.getStatus());

    servlet.destroy();
  }

  @Test
  public void testLoadBlockedURLSubstringsSkipsBlankLines() throws Exception {
    Path temp = Files.createTempFile("blocklist", ".txt");
    try {
      Files.write(temp, Arrays.asList("BAD.Example", "", "   ", "evil.example"), StandardCharsets.UTF_8);
      assertEquals(Arrays.asList("bad.example", "evil.example"),
          DecodeServlet.loadBlockedURLSubstrings(temp.toUri().toURL()));
      Files.write(temp, Collections.singletonList("   "), StandardCharsets.UTF_8);
      assertEquals(Collections.emptyList(),
          DecodeServlet.loadBlockedURLSubstrings(temp.toUri().toURL()));
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  @Test
  public void testBlockedURLCaseInsensitive() {
    assertTrue(DecodeServlet.isBlockedURL("http://EVIL.EXAMPLE/img.png",
        Collections.singletonList("evil.example")));
    assertFalse(DecodeServlet.isBlockedURL("http://good.example/img.png",
        Collections.singletonList("evil.example")));
  }

  @Test
  public void testTimeout() throws Exception {
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    config.addInitParameter("timeoutSec", "1");
    DecodeServlet servlet = new DecodeServlet();
    servlet.init(config);
    try {
      MockHttpServletResponse response = new MockHttpServletResponse();
      servlet.executeWithTimeout(() -> {
        Thread.sleep(2000);
        return DecodeServlet.DecodeOutcome.error("notfound");
      }, new MockHttpServletRequest(), response);
      assertEquals(HttpServletResponse.SC_REQUEST_TIMEOUT, response.getStatus());
      assertEquals(MediaType.PLAIN_TEXT_UTF_8.toString(), response.getContentType());
    } finally {
      servlet.destroy();
    }
  }

  @Test
  public void testRejectsWhenPoolFull() throws Exception {
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    config.addInitParameter("maxConcurrent", "1");
    DecodeServlet servlet = new DecodeServlet();
    servlet.init(config);
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread first = new Thread(() -> {
      try {
        servlet.executeWithTimeout(() -> {
          started.countDown();
          release.await(5, TimeUnit.SECONDS);
          return DecodeServlet.DecodeOutcome.error("notfound");
        }, new MockHttpServletRequest(), new MockHttpServletResponse());
      } catch (Exception ignored) {
        // ignored
      }
    });
    first.start();
    try {
      assertTrue(started.await(5, TimeUnit.SECONDS));
      MockHttpServletRequest secondRequest = new MockHttpServletRequest();
      secondRequest.setParameter("u", IMAGE_DATA_URI);
      MockHttpServletResponse secondResponse = new MockHttpServletResponse();
      servlet.doGet(secondRequest, secondResponse);
      assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, secondResponse.getStatus());

      // POST must also fail fast with 503 before parsing/buffering multipart uploads
      MockHttpServletRequest postRequest = new MockHttpServletRequest("POST", "/w/decode") {
        @Override
        public Collection<Part> getParts() {
          throw new AssertionError("getParts() must not be called when concurrency limit is reached");
        }
      };
      MockHttpServletResponse postResponse = new MockHttpServletResponse();
      servlet.doPost(postRequest, postResponse);
      assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, postResponse.getStatus());
    } finally {
      release.countDown();
      first.join(5000);
      servlet.destroy();
    }
  }

  @Test
  public void testDestroyRemovesLogHandler() throws Exception {
    Logger logger = Logger.getLogger("com.google.zxing");
    int before = logger.getHandlers().length;
    DecodeServlet servlet = new DecodeServlet();
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    servlet.init(config);
    assertEquals(before + 1, logger.getHandlers().length);
    servlet.destroy();
    assertEquals(before, logger.getHandlers().length);
  }

  @Test
  public void testHostAndAddressValidation() throws Exception {
    assertEquals("localhost", DecodeServlet.normalizeHost("LOCALHOST"));
    assertNull(DecodeServlet.normalizeHost("LOCALHOST."));
    assertNull(DecodeServlet.normalizeHost("example.com."));
    assertNull(DecodeServlet.normalizeHost("[2001:4860:4860::8888%25eth0]"));
    assertEquals("::1", DecodeServlet.normalizeHost("[::1]"));
    assertEquals("2001:4860:4860::8888", DecodeServlet.normalizeHost("[2001:4860:4860:0:0:0:0:8888]"));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("127.0.0.1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("127.1.2.3")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("172.16.0.1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("169.254.169.254")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("100.64.0.1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("0.0.0.0")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("fc00::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("::ffff:127.0.0.1")));
    assertTrue(DecodeServlet.isPublicAddress(InetAddress.getByName("8.8.8.8")));
  }

  @Test
  public void testPortValidationAndNormalizedURI() throws Exception {
    assertTrue(DecodeServlet.isAllowedPort("http", -1));
    assertTrue(DecodeServlet.isAllowedPort("http", 80));
    assertFalse(DecodeServlet.isAllowedPort("http", 443));
    assertFalse(DecodeServlet.isAllowedPort("http", 8080));
    assertTrue(DecodeServlet.isAllowedPort("https", -1));
    assertTrue(DecodeServlet.isAllowedPort("https", 443));
    assertFalse(DecodeServlet.isAllowedPort("https", 80));
    assertFalse(DecodeServlet.isAllowedPort("https", 8443));

    URI original = new URI("HTTPS://user@EXAMPLE.COM/my%20qr.png?a=1%262#frag");
    URI normalized = DecodeServlet.buildNormalizedURI("https", "example.com", -1, original);
    assertEquals("https://example.com/my%20qr.png?a=1%262", normalized.toString());
    assertEquals("example.com", normalized.toURL().getHost());

    URI ipv6 = new URI("http://[2001:4860:4860::8888]:80/qr.png");
    URI normalizedIPv6 = DecodeServlet.buildNormalizedURI("http", "2001:4860:4860::8888", 80, ipv6);
    assertEquals("http://[2001:4860:4860::8888]:80/qr.png", normalizedIPv6.toString());
  }

  @Test
  public void testDoGetRejectsTrailingDotAndDisallowedPort() throws Exception {
    DecodeServlet servlet = new DecodeServlet();
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    servlet.init(config);
    try {
      for (String uri : Arrays.asList(
          "http://example.com./qr.png",
          "http://example.com:8080/qr.png",
          "http://example.com:443/qr.png",
          "https://example.com:80/qr.png")) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("u", uri);
        MockHttpServletResponse response = new MockHttpServletResponse();
        servlet.doGet(request, response);
        assertEquals(uri, HttpServletResponse.SC_FORBIDDEN, response.getStatus());
      }
    } finally {
      servlet.destroy();
    }
  }

  @Test
  public void testResolvedIPRateLimiting() throws Exception {
    Timer timer = new Timer("testResolvedIPRateLimiting", true);
    try {
      DoSTracker tracker = new DoSTracker(timer, "test", 2, 60_000L, 100, null);
      InetAddress[] sharedIP = {InetAddress.getByName("8.8.8.8")};
      assertFalse(DecodeServlet.isAnyAddressBanned(tracker, "a.example.com", sharedIP));
      assertFalse(DecodeServlet.isAnyAddressBanned(tracker, "b.example.com", sharedIP));
      assertTrue(DecodeServlet.isAnyAddressBanned(tracker, "c.example.com", sharedIP));

      // IP literal already tracked via normalizedHost should not be double-counted (IPv4 and IPv6)
      InetAddress[] literalIP = {InetAddress.getByName("9.9.9.9")};
      assertFalse(tracker.isBanned("9.9.9.9"));
      assertFalse(DecodeServlet.isAnyAddressBanned(tracker, "9.9.9.9", literalIP));
      assertFalse(tracker.isBanned("9.9.9.9"));
      assertFalse(DecodeServlet.isAnyAddressBanned(tracker, "9.9.9.9", literalIP));
      assertTrue(tracker.isBanned("9.9.9.9"));

      String ipv6Host = DecodeServlet.normalizeHost("[2001:4860:4860:0:0:0:0:8888]");
      InetAddress[] literalIPv6 = {InetAddress.getByName("2001:4860:4860::8888")};
      assertFalse(tracker.isBanned(ipv6Host));
      assertFalse(DecodeServlet.isAnyAddressBanned(tracker, ipv6Host, literalIPv6));
      assertFalse(tracker.isBanned(ipv6Host));
      assertFalse(DecodeServlet.isAnyAddressBanned(tracker, ipv6Host, literalIPv6));
      assertTrue(tracker.isBanned(ipv6Host));
    } finally {
      timer.cancel();
    }
  }

  @Test
  public void testIPv6AddressValidation() throws Exception {
    // Non-global / embedded-IPv4 prefixes outside 2000::/3
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("64:ff9b::169.254.169.254")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("64:ff9b:1::127.0.0.1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("::ffff:0:127.0.0.1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("::127.0.0.1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("100::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("4000::1")));
    // Excluded transition and special-use prefixes within 2000::/3
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2002:7f00:1::")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2001::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:db8::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:2::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:10::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:1f::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:20::1")));
    assertFalse(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:2f::1")));
    // Legitimate global unicast IPv6 addresses
    assertTrue(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:4860:4860::8888")));
    assertTrue(DecodeServlet.isPublicAddress(InetAddress.getByName("2606:4700:4700::1111")));
    assertTrue(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:2:1::1")));
    assertTrue(DecodeServlet.isPublicAddress(InetAddress.getByName("2001:30::1")));
  }

  @Test
  public void testProcessStreamRejectsHugeDimensionsBeforeDecode() throws Exception {
    // Valid PNG header declaring 10000x10000 pixels (100 MP > MAX_PIXELS) with no real pixel payload
    byte[] pngHeader = {
        (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n',
        0, 0, 0, 13, 'I', 'H', 'D', 'R',
        0, 0, 0x27, 0x10, // width = 10000
        0, 0, 0x27, 0x10, // height = 10000
        1, 0, 0, 0, 0,    // 1-bit grayscale
        0, 0, 0, 0        // dummy CRC
    };
    DecodeServlet.DecodeOutcome outcome = DecodeServlet.processStream(new ByteArrayInputStream(pngHeader));
    assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, outcome.getErrorStatus());
  }

  @Test
  public void testDoPostSkipsNonFilePart() throws Exception {
    String base64 = IMAGE_DATA_URI.substring(IMAGE_DATA_URI.indexOf("base64,") + 7).replace("%2B", "+");
    byte[] pngBytes = Base64.getDecoder().decode(base64);
    Part textField = simplePart("full", null, "false".getBytes(StandardCharsets.UTF_8));
    Part filePart = simplePart("f", "qr.png", pngBytes);
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/w/decode") {
      @Override
      public Collection<Part> getParts() {
        return Arrays.asList(textField, filePart);
      }
    };
    request.setParameter("full", "false");
    MockHttpServletResponse response = new MockHttpServletResponse();
    DecodeServlet servlet = new DecodeServlet();
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    servlet.init(config);
    try {
      servlet.doPost(request, response);
      assertEquals(HttpServletResponse.SC_OK, response.getStatus());
      assertEquals("--error-correction_level\n", response.getContentAsString());
    } finally {
      servlet.destroy();
    }
  }

  private static Part simplePart(String name, String submittedFileName, byte[] data) {
    return new Part() {
      @Override
      public InputStream getInputStream() {
        return new ByteArrayInputStream(data);
      }

      @Override
      public String getContentType() {
        return submittedFileName == null ? "text/plain" : "image/png";
      }

      @Override
      public String getName() {
        return name;
      }

      @Override
      public String getSubmittedFileName() {
        return submittedFileName;
      }

      @Override
      public long getSize() {
        return data.length;
      }

      @Override
      public void write(String fileName) throws IOException {
        throw new UnsupportedOperationException();
      }

      @Override
      public void delete() {
        // no-op
      }

      @Override
      public String getHeader(String headerName) {
        return "Content-Disposition".equalsIgnoreCase(headerName) ? "form-data; name=\"" + name + "\"" : null;
      }

      @Override
      public Collection<String> getHeaders(String headerName) {
        String value = getHeader(headerName);
        return value == null ? Collections.emptyList() : Collections.singletonList(value);
      }

      @Override
      public Collection<String> getHeaderNames() {
        return Collections.singletonList("Content-Disposition");
      }
    };
  }

  @Test
  public void testDataURIRejectsHugeDimensionsBeforeDecode() throws Exception {
    byte[] pngHeader = {
        (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n',
        0, 0, 0, 13, 'I', 'H', 'D', 'R',
        0, 0, 0x27, 0x10,
        0, 0, 0x27, 0x10,
        1, 0, 0, 0, 0,
        0, 0, 0, 0
    };
    String dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(pngHeader);
    DecodeServlet servlet = new DecodeServlet();
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    servlet.init(config);
    try {
      MockHttpServletRequest request = new MockHttpServletRequest();
      request.setParameter("u", dataUri);
      MockHttpServletResponse response = new MockHttpServletResponse();
      servlet.doGet(request, response);
      assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, response.getStatus());
    } finally {
      servlet.destroy();
    }
  }
  @Test
  public void testSlowStreamIsAbortedAtDeadline() throws Exception {
    DecodeServlet servlet = new DecodeServlet();
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    servlet.init(config);
    // Simulates a slow-trickle response: read() blocks (ignoring interrupts) until the stream is closed
    CountDownLatch closed = new CountDownLatch(1);
    InputStream blockingStream = new InputStream() {
      @Override
      public int read() throws IOException {
        try {
          closed.await();
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
        throw new IOException("closed");
      }

      @Override
      public void close() {
        closed.countDown();
      }
    };
    try {
      long start = System.nanoTime();
      long deadline = start + TimeUnit.MILLISECONDS.toNanos(300);
      assertNull(servlet.processStreamBeforeDeadline(blockingStream, deadline));
      assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 5000);
      assertEquals(0, closed.getCount());
    } finally {
      servlet.destroy();
    }
  }

}
