/*
 * Copyright 2026 ZXing authors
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

import com.google.common.io.ByteStreams;
import org.junit.Assert;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Tests {@link PinnedHTTPConnection}.
 */
public final class PinnedHTTPConnectionTestCase extends Assert {

  @Test
  public void testConnectsToPinnedAddressWithOriginalHost() throws Exception {
    InetAddress loopback = InetAddress.getLoopbackAddress();
    try (ServerSocket server = new ServerSocket(0, 1, loopback)) {
      CompletableFuture<List<String>> requestLines = CompletableFuture.supplyAsync(() -> {
        try (Socket client = server.accept()) {
          BufferedReader reader =
              new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
          List<String> lines = new ArrayList<>();
          String line;
          while ((line = reader.readLine()) != null && !line.isEmpty()) {
            lines.add(line);
          }
          OutputStream out = client.getOutputStream();
          out.write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nTransfer-Encoding: chunked\r\n\r\n" +
              "5;ext=1\r\nHello\r\n7\r\n, world\r\n0\r\nTrailer: x\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
          out.flush();
          return lines;
        } catch (Exception e) {
          throw new IllegalStateException(e);
        }
      });

      // "pinned.invalid" can't resolve, so this only works if the given address is used
      URI uri = URI.create("http://pinned.invalid:" + server.getLocalPort() + "/a%20b?c=d");
      try (PinnedHTTPConnection connection = new PinnedHTTPConnection()) {
        connection.get(uri, loopback, 5000, "test");
        assertEquals(200, connection.getStatusCode());
        assertEquals("image/png", connection.getHeader("content-type"));
        assertEquals(-1L, connection.getContentLength());
        assertEquals("Hello, world",
            new String(ByteStreams.toByteArray(connection.getBody()), StandardCharsets.US_ASCII));
      }

      List<String> lines = requestLines.get(5, TimeUnit.SECONDS);
      assertEquals("GET /a%20b?c=d HTTP/1.1", lines.get(0));
      assertTrue(lines.contains("Host: pinned.invalid:" + server.getLocalPort()));
    }
  }

  @Test
  public void testInterimResponseAndContentLength() throws Exception {
    InetAddress loopback = InetAddress.getLoopbackAddress();
    try (ServerSocket server = new ServerSocket(0, 1, loopback)) {
      CompletableFuture<Void> serverTask = CompletableFuture.runAsync(() -> {
        try (Socket client = server.accept()) {
          BufferedReader reader =
              new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
          String line;
          while ((line = reader.readLine()) != null && !line.isEmpty()) {
            // drain request
          }
          OutputStream out = client.getOutputStream();
          out.write(("HTTP/1.1 100 Continue\r\n\r\n" +
              "HTTP/1.1 200 OK\r\nContent-Length: 5\r\n\r\nHelloEXTRA").getBytes(StandardCharsets.US_ASCII));
          out.flush();
        } catch (Exception e) {
          throw new IllegalStateException(e);
        }
      });

      URI uri = URI.create("http://pinned.invalid:" + server.getLocalPort() + "/img.png");
      try (PinnedHTTPConnection connection = new PinnedHTTPConnection()) {
        connection.get(uri, loopback, 5000, "test");
        assertEquals(200, connection.getStatusCode());
        assertEquals(5L, connection.getContentLength());
        assertEquals("Hello",
            new String(ByteStreams.toByteArray(connection.getBody()), StandardCharsets.US_ASCII));
      }
      serverTask.get(5, TimeUnit.SECONDS);
    }
  }

  @Test
  public void testHttpsSendsSNIToPinnedAddress() throws Exception {
    InetAddress loopback = InetAddress.getLoopbackAddress();
    try (ServerSocket server = new ServerSocket(0, 1, loopback)) {
      CompletableFuture<byte[]> clientHello = CompletableFuture.supplyAsync(() -> {
        try (Socket client = server.accept()) {
          InputStream in = client.getInputStream();
          byte[] header = new byte[5];
          ByteStreams.readFully(in, header);
          int recordLen = ((header[3] & 0xFF) << 8) | (header[4] & 0xFF);
          byte[] payload = new byte[recordLen];
          ByteStreams.readFully(in, payload);
          return payload;
        } catch (Exception e) {
          throw new IllegalStateException(e);
        }
      });

      // Server closes after reading ClientHello, so handshake fails; check it connected via pinned address with SNI
      URI uri = URI.create("https://pinned.invalid:" + server.getLocalPort() + "/");
      try (PinnedHTTPConnection connection = new PinnedHTTPConnection()) {
        try {
          connection.get(uri, loopback, 5000, "test");
          fail("Expected handshake failure");
        } catch (IOException expected) {
          // expected
        }
      }

      String helloText = new String(clientHello.get(5, TimeUnit.SECONDS), StandardCharsets.ISO_8859_1);
      assertTrue(helloText.contains("pinned.invalid"));
    }
  }

}
