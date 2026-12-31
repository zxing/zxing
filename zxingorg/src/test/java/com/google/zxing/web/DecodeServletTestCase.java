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
import org.springframework.mock.web.MockServletContext;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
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
  public void testBlockedURLCaseInsensitive() throws Exception {
    assertTrue(DecodeServlet.isBlockedURL("http://EVIL.EXAMPLE/img.png",
        Collections.singletonList("evil.example")));
    assertTrue(DecodeServlet.isBlockedURL("http://evil.example/img.png",
        Collections.singletonList("EVIL.EXAMPLE")));
    assertFalse(DecodeServlet.isBlockedURL("http://good.example/img.png",
        Collections.singletonList("evil.example")));

    Path temp = Files.createTempFile("blocklist", ".txt");
    try {
      Files.write(temp, Collections.singletonList("evil.example"), StandardCharsets.UTF_8);
      URL blocklistURL = temp.toUri().toURL();
      MockServletContext context = new MockServletContext() {
        @Override
        public ClassLoader getClassLoader() {
          return new ClassLoader(super.getClassLoader()) {
            @Override
            public URL getResource(String name) {
              if ("private/uri-block-substrings.txt".equals(name)) {
                return blocklistURL;
              }
              return super.getResource(name);
            }
          };
        }

        @Override
        public void log(String message) {
          // Avoid logging through com.google.zxing.* logger attached to ServletContextLogHandler
        }

        @Override
        public void log(String message, Throwable t) {
          // no-op
        }
      };
      MockServletConfig config = new MockServletConfig(context);
      config.addInitParameter("maxAccessPerTime", "100");
      config.addInitParameter("accessTimeSec", "100");
      config.addInitParameter("maxEntries", "100");
      DecodeServlet servlet = new DecodeServlet();
      try {
        servlet.init(config);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("u", "http://EVIL.EXAMPLE/img.png");
        MockHttpServletResponse response = new MockHttpServletResponse();
        servlet.doGet(request, response);
        assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
      } finally {
        servlet.destroy();
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  @Test
  public void testProcessResponseRejectsHugeContentLength() throws Exception {
    HttpURLConnection connection = new HttpURLConnection(URI.create("http://example.com/huge.png").toURL()) {
      @Override
      public void disconnect() {
        // no-op
      }

      @Override
      public boolean usingProxy() {
        return false;
      }

      @Override
      public void connect() {
        // no-op
      }

      @Override
      public String getHeaderField(String name) {
        return "content-length".equalsIgnoreCase(name) ? "3000000000" : null;
      }

      @Override
      public InputStream getInputStream() {
        throw new AssertionError("Should reject huge Content-Length before reading stream");
      }
    };
    DecodeServlet.DecodeOutcome outcome = DecodeServlet.processResponse(
        connection, HttpServletResponse.SC_OK, "http://example.com/huge.png");
    assertEquals(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, outcome.getErrorStatus());
  }

  @Test
  public void testProcessImageReturnsNullWhenInterrupted() throws Exception {
    BufferedImage blankImage = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
    Thread.currentThread().interrupt();
    DecodeServlet.DecodeOutcome outcome;
    try {
      outcome = DecodeServlet.processImage(blankImage);
    } finally {
      assertTrue(Thread.interrupted());
    }
    assertNull(outcome);
  }

  @Test
  public void testTimeoutReturns408WithoutTouchingRequestOrResponse() throws Exception {
    MockServletConfig config = new MockServletConfig();
    config.addInitParameter("maxAccessPerTime", "100");
    config.addInitParameter("accessTimeSec", "100");
    config.addInitParameter("maxEntries", "100");
    config.addInitParameter("timeoutSec", "1");
    config.addInitParameter("maxConcurrent", "2");
    DecodeServlet servlet = new DecodeServlet();
    servlet.init(config);
    try {
      CountDownLatch allowFinish = new CountDownLatch(1);
      CountDownLatch workerDone = new CountDownLatch(1);
      MockHttpServletRequest request = new MockHttpServletRequest();
      MockHttpServletResponse response = new MockHttpServletResponse();

      servlet.executeWithTimeout(() -> {
        try {
          while (allowFinish.getCount() > 0) {
            try {
              allowFinish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
              // Keep waiting uninterruptibly so the worker finishes after timeout
            }
          }
          return DecodeServlet.DecodeOutcome.error("notfound");
        } finally {
          Thread.interrupted();
          workerDone.countDown();
        }
      }, request, response);

      allowFinish.countDown();
      assertTrue(workerDone.await(5, TimeUnit.SECONDS));

      assertNull(request.getAttribute("title"));
      assertNull(request.getAttribute("text"));
      assertNull(response.getForwardedUrl());
      assertEquals(HttpServletResponse.SC_REQUEST_TIMEOUT, response.getStatus());
      assertEquals(MediaType.PLAIN_TEXT_UTF_8.toString(), response.getContentType());
      assertEquals("Request took too long", response.getContentAsString());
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
    config.addInitParameter("timeoutSec", "5");
    config.addInitParameter("maxConcurrent", "1");
    DecodeServlet servlet = new DecodeServlet();
    servlet.init(config);

    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Thread first = new Thread(() -> {
      try {
        servlet.executeWithTimeout(() -> {
          started.countDown();
          try {
            release.await(5, TimeUnit.SECONDS);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          }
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
      assertEquals(MediaType.PLAIN_TEXT_UTF_8.toString(), secondResponse.getContentType());
      assertEquals("Server busy", secondResponse.getContentAsString());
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
    assertEquals("localhost", DecodeServlet.normalizeHost("LOCALHOST."));
    assertEquals("::1", DecodeServlet.normalizeHost("[::1]"));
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

}
