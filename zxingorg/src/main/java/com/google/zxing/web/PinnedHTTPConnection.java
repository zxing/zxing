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
import com.google.common.net.InetAddresses;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Minimal HTTP/1.1 GET client that connects to a given, already-validated {@link InetAddress} instead of
 * resolving the URI's host name again. Standard HTTP clients do their own DNS lookup, and a DNS rebinding
 * attacker can answer that second lookup with an internal address after the first one passed validation.
 * The URI's host name is still used for the {@code Host} header, TLS SNI and certificate verification.
 *
 * <p>{@link #close()} may be called from another thread to abort a blocked connect or read.</p>
 */
final class PinnedHTTPConnection implements Closeable {

  private static final int MAX_LINE_LENGTH = 8192;
  private static final int MAX_HEADERS = 100;
  private static final int MAX_INTERIM_RESPONSES = 10;

  // NO_PROXY: a plain new Socket() would honor any configured SOCKS proxy and bypass the address checks
  private final Socket socket = new Socket(Proxy.NO_PROXY);
  private int statusCode;
  private Map<String,String> headers = Collections.emptyMap();
  private InputStream body;

  /**
   * Connects to {@code address}, sends a GET request for {@code uri}, and reads the response
   * status and headers.
   *
   * @param uri absolute http or https URI to request
   * @param address address to connect to, which should be a validated resolution of the URI's host
   * @param connectTimeoutMillis timeout for establishing the TCP connection
   * @param userAgent value of User-Agent header
   * @throws IOException if the connection fails or the response is malformed
   */
  void get(URI uri, InetAddress address, int connectTimeoutMillis, String userAgent) throws IOException {
    // Raw components of the ASCII form can't contain non-ASCII or control characters, so they're safe to send
    URI asciiURI = URI.create(uri.toASCIIString());
    String scheme = asciiURI.getScheme();
    boolean https = "https".equalsIgnoreCase(scheme);
    if (!https && !"http".equalsIgnoreCase(scheme)) {
      throw new IOException("Unsupported scheme: " + scheme);
    }
    String host = asciiURI.getHost(); // IPv6 literals keep their brackets here, as the Host header needs
    if (host == null || host.isEmpty()) {
      throw new IOException("Missing host");
    }
    String bareHost = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    int defaultPort = https ? 443 : 80;
    int port = asciiURI.getPort() == -1 ? defaultPort : asciiURI.getPort();

    socket.connect(new InetSocketAddress(address, port), connectTimeoutMillis);
    Socket connected = socket;
    if (https) {
      SSLSocketFactory factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
      SSLSocket sslSocket = (SSLSocket) factory.createSocket(socket, bareHost, port, true);
      SSLParameters params = sslSocket.getSSLParameters();
      // Verify the certificate against the host name, not the address actually connected to
      params.setEndpointIdentificationAlgorithm("HTTPS");
      if (!InetAddresses.isInetAddress(bareHost)) {
        try {
          params.setServerNames(Collections.singletonList(new SNIHostName(bareHost)));
        } catch (IllegalArgumentException iae) {
          throw new IOException("Invalid TLS host name: " + bareHost, iae);
        }
      }
      sslSocket.setSSLParameters(params);
      sslSocket.startHandshake();
      connected = sslSocket;
    }

    StringBuilder request = new StringBuilder("GET ");
    String rawPath = asciiURI.getRawPath();
    request.append(rawPath == null || rawPath.isEmpty() ? "/" : rawPath);
    if (asciiURI.getRawQuery() != null) {
      request.append('?').append(asciiURI.getRawQuery());
    }
    request.append(" HTTP/1.1\r\nHost: ").append(host);
    if (port != defaultPort) {
      request.append(':').append(port);
    }
    request.append("\r\nUser-Agent: ").append(userAgent)
        .append("\r\nAccept-Encoding: identity\r\nConnection: close\r\n\r\n");
    OutputStream out = connected.getOutputStream();
    out.write(request.toString().getBytes(StandardCharsets.US_ASCII));
    out.flush();

    InputStream in = new BufferedInputStream(connected.getInputStream());
    // Skip any interim 1xx responses (other than 101 Switching Protocols)
    int interimResponses = 0;
    do {
      if (interimResponses++ >= MAX_INTERIM_RESPONSES) {
        throw new IOException("Too many interim responses");
      }
      statusCode = parseStatusLine(readLine(in));
      headers = readHeaders(in);
    } while (statusCode >= 100 && statusCode < 200 && statusCode != 101);

    String transferEncoding = getHeader("Transfer-Encoding");
    if (transferEncoding != null && transferEncoding.toLowerCase(Locale.ROOT).contains("chunked")) {
      body = new ChunkedInputStream(in);
    } else {
      long contentLength = getContentLength();
      // Without a length, the body runs until the server closes the connection
      body = contentLength >= 0 ? ByteStreams.limit(in, contentLength) : in;
    }
  }

  int getStatusCode() {
    return statusCode;
  }

  /**
   * @param name header name, case-insensitive
   * @return first value of the header, or null if absent
   */
  String getHeader(String name) {
    return headers.get(name.toLowerCase(Locale.ROOT));
  }

  /**
   * @return declared length of the body, or -1 if not known (including for chunked responses)
   */
  long getContentLength() {
    String transferEncoding = getHeader("Transfer-Encoding");
    String contentLength = getHeader("Content-Length");
    if (transferEncoding != null || contentLength == null) {
      return -1L;
    }
    try {
      return Math.max(-1L, Long.parseLong(contentLength));
    } catch (NumberFormatException ignored) {
      return -1L;
    }
  }

  InputStream getBody() {
    return body;
  }

  @Override
  public void close() {
    // Closes only the underlying socket, which also aborts any TLS layer over it. Closing the SSLSocket
    // would try to send close_notify, which can block, and this may run on a shared Timer thread.
    try {
      socket.close();
    } catch (IOException ignored) {
      // ignored
    }
  }

  private static int parseStatusLine(String line) throws IOException {
    // Like "HTTP/1.1 200 OK" (reason phrase is optional)
    if ((!line.startsWith("HTTP/1.1 ") && !line.startsWith("HTTP/1.0 ")) ||
        line.length() < 12 ||
        (line.length() > 12 && line.charAt(12) != ' ')) {
      throw new IOException("Bad status line: " + line);
    }
    try {
      int status = Integer.parseInt(line.substring(9, 12));
      if (status < 100 || status > 999) {
        throw new IOException("Bad status line: " + line);
      }
      return status;
    } catch (NumberFormatException nfe) {
      throw new IOException("Bad status line: " + line, nfe);
    }
  }

  private static Map<String,String> readHeaders(InputStream in) throws IOException {
    Map<String,String> result = new HashMap<>();
    String line;
    int count = 0;
    while (!(line = readLine(in)).isEmpty()) {
      if (++count > MAX_HEADERS) {
        throw new IOException("Too many headers");
      }
      int colon = line.indexOf(':');
      if (colon <= 0) {
        throw new IOException("Bad header: " + line);
      }
      String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
      String value = line.substring(colon + 1).trim();
      if ("transfer-encoding".equals(name)) {
        result.merge(name, value, (first, next) -> first + ", " + next);
      } else {
        result.putIfAbsent(name, value);
      }
    }
    return result;
  }

  /**
   * @return next line, without its CRLF or LF terminator
   */
  private static String readLine(InputStream in) throws IOException {
    ByteArrayOutputStream line = new ByteArrayOutputStream();
    int b;
    while ((b = in.read()) != '\n') {
      if (b < 0) {
        throw new EOFException("Unexpected end of response");
      }
      if (line.size() >= MAX_LINE_LENGTH) {
        throw new IOException("Line too long");
      }
      line.write(b);
    }
    String result = line.toString(StandardCharsets.ISO_8859_1);
    return result.endsWith("\r") ? result.substring(0, result.length() - 1) : result;
  }

  /**
   * Decodes a body sent with {@code Transfer-Encoding: chunked}.
   */
  private static final class ChunkedInputStream extends InputStream {

    private final InputStream in;
    private long chunkRemaining;
    private boolean done;

    ChunkedInputStream(InputStream in) {
      this.in = in;
    }

    @Override
    public int read() throws IOException {
      byte[] b = new byte[1];
      return read(b, 0, 1) < 0 ? -1 : b[0] & 0xFF;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
      Objects.checkFromIndexSize(off, len, b.length);
      if (len == 0) {
        return 0;
      }
      if (done) {
        return -1;
      }
      if (chunkRemaining == 0) {
        // Chunk size is in hex, possibly followed by ";extensions"
        String sizeLine = readLine(in);
        int semicolon = sizeLine.indexOf(';');
        String size = (semicolon >= 0 ? sizeLine.substring(0, semicolon) : sizeLine).trim();
        try {
          chunkRemaining = Long.parseLong(size, 16);
        } catch (NumberFormatException nfe) {
          throw new IOException("Bad chunk size: " + sizeLine, nfe);
        }
        if (chunkRemaining < 0) {
          throw new IOException("Bad chunk size: " + sizeLine);
        }
        if (chunkRemaining == 0) {
          // Last chunk; skip trailers
          readHeaders(in);
          done = true;
          return -1;
        }
      }
      int read = in.read(b, off, (int) Math.min(len, chunkRemaining));
      if (read < 0) {
        throw new EOFException("Truncated chunk");
      }
      chunkRemaining -= read;
      if (chunkRemaining == 0 && !readLine(in).isEmpty()) {
        throw new IOException("Missing CRLF after chunk");
      }
      return read;
    }
  }

}
