/*
 * Copyright 2008 ZXing authors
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

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.ChecksumException;
import com.google.zxing.DecodeHintType;
import com.google.zxing.FormatException;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.Reader;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.GenericMultipleBarcodeReader;
import com.google.zxing.multi.MultipleBarcodeReader;

import com.google.common.io.ByteStreams;
import com.google.common.io.CountingInputStream;
import com.google.common.io.Resources;
import com.google.common.net.HttpHeaders;
import com.google.common.net.MediaType;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.Proxy;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.Timer;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebInitParam;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

/**
 * {@link HttpServlet} which decodes images containing barcodes. Given a URL, it will
 * retrieve the image and decode it. It can also process image files uploaded via POST.
 *
 * @author Sean Owen
 */
@MultipartConfig(
    maxFileSize = 1L << 26, // ~64MB
    maxRequestSize = 1L << 26, // ~64MB
    fileSizeThreshold = 1 << 23, // ~8MB
    location = "/tmp")
@WebServlet(value = "/w/decode", loadOnStartup = 1, initParams = {
  @WebInitParam(name = "maxAccessPerTime", value = "120"),
  @WebInitParam(name = "accessTimeSec", value = "120"),
  @WebInitParam(name = "maxEntries", value = "100000"),
  @WebInitParam(name = "timeoutSec", value = "10")
})
public final class DecodeServlet extends HttpServlet {

  private static final Logger log = Logger.getLogger(DecodeServlet.class.getName());

  private static final Pattern WHITESPACE = Pattern.compile("\\s+");
  // No real reason to let people upload more than ~64MB
  private static final long MAX_IMAGE_SIZE = 1L << 26;
  private static final long MAX_BASE64_LENGTH = ((MAX_IMAGE_SIZE + 2) / 3) * 4;
  // No real reason to deal with more than ~32 megapixels
  private static final int MAX_PIXELS = 1 << 25;
  private static final int MAX_REDIRECTS = 5;
  private static final String BASE64_TOKEN = "base64,";
  private static final int DEFAULT_MAX_CONCURRENT =
      Math.max(4, Runtime.getRuntime().availableProcessors() * 2);
  private static final int DEFAULT_TIMEOUT_SEC = 10;
  private static final Map<DecodeHintType,Object> HINTS;
  private static final Map<DecodeHintType,Object> HINTS_PURE;

  static {
    HINTS = new EnumMap<>(DecodeHintType.class);
    HINTS.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    HINTS.put(DecodeHintType.POSSIBLE_FORMATS, EnumSet.allOf(BarcodeFormat.class));
    HINTS_PURE = new EnumMap<>(HINTS);
    HINTS_PURE.put(DecodeHintType.PURE_BARCODE, Boolean.TRUE);
  }

  private ServletContextLogHandler logHandler;
  private Collection<String> blockedURLSubstrings;
  private Timer timer;
  private DoSTracker destHostTracker;
  private ExecutorService executorService;
  private int timeoutSec;

  @Override
  public void init(ServletConfig servletConfig) throws ServletException {
    Logger logger = Logger.getLogger("com.google.zxing");
    ServletContext context = servletConfig.getServletContext();
    logHandler = new ServletContextLogHandler(context);
    logger.addHandler(logHandler);

    URL blockURL = context.getClassLoader().getResource("private/uri-block-substrings.txt");
    if (blockURL == null) {
      blockedURLSubstrings = Collections.emptyList();
    } else {
      try {
        blockedURLSubstrings = loadBlockedURLSubstrings(blockURL);
      } catch (IOException ioe) {
        throw new ServletException(ioe);
      }
      log.info("Blocking URIs containing: " + blockedURLSubstrings);
    }

    int maxAccessPerTime = Integer.parseInt(servletConfig.getInitParameter("maxAccessPerTime"));
    int accessTimeSec = Integer.parseInt(servletConfig.getInitParameter("accessTimeSec"));
    long accessTimeMS = TimeUnit.MILLISECONDS.convert(accessTimeSec, TimeUnit.SECONDS);
    int maxEntries = Integer.parseInt(servletConfig.getInitParameter("maxEntries"));

    String name = getClass().getSimpleName();
    timer = new Timer(name);
    destHostTracker = new DoSTracker(timer, name, maxAccessPerTime, accessTimeMS, maxEntries, null);

    String maxConcurrentParam = servletConfig.getInitParameter("maxConcurrent");
    int maxConcurrent = maxConcurrentParam == null
        ? DEFAULT_MAX_CONCURRENT
        : Integer.parseInt(maxConcurrentParam);
    ThreadPoolExecutor pool = new ThreadPoolExecutor(
        maxConcurrent, maxConcurrent, 60L, TimeUnit.SECONDS, new SynchronousQueue<>());
    pool.allowCoreThreadTimeOut(true);
    executorService = pool;

    String timeoutSecParam = servletConfig.getInitParameter("timeoutSec");
    timeoutSec = timeoutSecParam == null
        ? DEFAULT_TIMEOUT_SEC
        : Integer.parseInt(timeoutSecParam);
  }

  static Collection<String> loadBlockedURLSubstrings(URL blockURL) throws IOException {
    Collection<String> result = new ArrayList<>();
    for (String line : Resources.readLines(blockURL, StandardCharsets.UTF_8)) {
      String trimmed = line.trim().toLowerCase(Locale.ROOT);
      if (!trimmed.isEmpty()) {
        result.add(trimmed);
      }
    }
    return result;
  }

  @Override
  public void destroy() {
    if (logHandler != null) {
      Logger.getLogger("com.google.zxing").removeHandler(logHandler);
      logHandler = null;
    }
    if (timer != null) {
      timer.cancel();
    }
    if (executorService != null) {
      executorService.shutdownNow();
      try {
        executorService.awaitTermination(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }

  @Override
  protected void doGet(HttpServletRequest request,
                       HttpServletResponse response) throws ServletException, IOException {

    String imageURIString = request.getParameter("u");
    if (imageURIString == null || imageURIString.isEmpty()) {
      log.info("URI was empty");
      errorResponse(request, response, "badurl");
      return;
    }

    // Remove any whitespace to sanitize; none is valid anyway
    imageURIString = WHITESPACE.matcher(imageURIString).replaceAll("");

    if (isBlockedURL(imageURIString)) {
      log.info("Disallowed URI " + imageURIString);
      errorResponse(request, response, HttpServletResponse.SC_FORBIDDEN, "badurl");
      return;
    }

    URI imageURI;
    try {
      imageURI = new URI(imageURIString);
      // Assume http: if not specified
      if (imageURI.getScheme() == null) {
        imageURI = new URI("http://" + imageURIString);
      }
    } catch (URISyntaxException e) {
      log.info("Error " + e + " while parsing URI: " + imageURIString);
      errorResponse(request, response, "badurl");
      return;
    }

    URI targetURI = imageURI;
    String sanitizedURIString = imageURIString;
    executeWithTimeout(() -> decodeURI(targetURI, sanitizedURIString), request, response);
  }

  private DecodeOutcome decodeURI(URI imageURI, String originalURIString) throws ServletException, IOException {
    // Shortcut for data URI
    if ("data".equalsIgnoreCase(imageURI.getScheme())) {
      byte[] imageBytes;
      try {
        imageBytes = decodeDataURI(imageURI);
      } catch (IllegalArgumentException iae) {
        log.info("Data URI too large: " + iae.getMessage());
        return DecodeOutcome.error(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
      } catch (IOException ioe) {
        log.info("Error " + ioe + " while reading data URI: " + originalURIString);
        return DecodeOutcome.error("badurl");
      }
      try (InputStream is = new ByteArrayInputStream(imageBytes)) {
        return processStream(is);
      }
    }

    URI currentURI = imageURI;
    for (int redirects = 0; ; redirects++) {
      if (Thread.currentThread().isInterrupted()) {
        return null;
      }
      String currentURIString = currentURI.toString();
      if (isBlockedURL(currentURIString)) {
        log.info("Disallowed URI " + currentURIString);
        return DecodeOutcome.error(HttpServletResponse.SC_FORBIDDEN, "badurl");
      }

      String scheme = currentURI.getScheme();
      if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
        log.info("URL protocol was not valid: " + currentURIString);
        return DecodeOutcome.error("badurl");
      }

      String protocol = scheme.toLowerCase(Locale.ROOT);
      int port = currentURI.getPort();
      if (!isAllowedPort(protocol, port)) {
        log.info("Disallowed URL port: " + currentURIString);
        return DecodeOutcome.error(HttpServletResponse.SC_FORBIDDEN, "badurl");
      }

      String normalizedHost = normalizeHost(currentURI.getHost());
      if (normalizedHost == null) {
        log.info("Disallowed host in URI: " + currentURIString);
        return DecodeOutcome.error(HttpServletResponse.SC_FORBIDDEN, "badurl");
      }

      // Rebuild the URI/URL with normalizedHost so resolveAllowedAddresses and HttpURLConnection
      // look up the exact same hostname key in the JVM DNS cache.
      URI normalizedURI;
      URL imageURL;
      try {
        normalizedURI = buildNormalizedURI(protocol, normalizedHost, port, currentURI);
        imageURL = normalizedURI.toURL();
      } catch (URISyntaxException | MalformedURLException ignored) {
        log.info("URI is not a URL: " + currentURIString);
        return DecodeOutcome.error("badurl");
      }

      String normalizedURIString = normalizedURI.toString();
      if (!normalizedURIString.equals(currentURIString) && isBlockedURL(normalizedURIString)) {
        log.info("Disallowed URI " + normalizedURIString);
        return DecodeOutcome.error(HttpServletResponse.SC_FORBIDDEN, "badurl");
      }
      currentURI = normalizedURI;
      currentURIString = normalizedURIString;

      if (destHostTracker.isBanned(normalizedHost)) {
        return DecodeOutcome.error(HttpServletResponse.SC_FORBIDDEN, "badurl");
      }

      InetAddress[] addresses = resolveAllowedAddresses(normalizedHost);
      if (addresses == null || isAnyAddressBanned(destHostTracker, normalizedHost, addresses)) {
        return DecodeOutcome.error(HttpServletResponse.SC_FORBIDDEN, "badurl");
      }

      HttpURLConnection connection;
      try {
        connection = (HttpURLConnection) imageURL.openConnection(Proxy.NO_PROXY);
      } catch (IllegalArgumentException ignored) {
        log.info("URL could not be opened: " + currentURIString);
        return DecodeOutcome.error("badurl");
      }

      connection.setAllowUserInteraction(false);
      connection.setInstanceFollowRedirects(false);
      connection.setReadTimeout(5000);
      connection.setConnectTimeout(5000);
      connection.setRequestProperty(HttpHeaders.USER_AGENT, "zxing.org");
      connection.setRequestProperty(HttpHeaders.CONNECTION, "close");

      try {
        try {
          connection.connect();
        } catch (Exception e) {
          log.info("Error " + e + " connecting to " + currentURIString);
          return DecodeOutcome.error("badurl");
        }

        int responseCode = connection.getResponseCode();
        if (isRedirect(responseCode)) {
          if (redirects >= MAX_REDIRECTS) {
            log.info("Too many redirects from " + currentURIString);
            return DecodeOutcome.error("badurl");
          }
          String location = connection.getHeaderField(HttpHeaders.LOCATION);
          if (location == null || location.isEmpty()) {
            log.info("Redirect missing Location from " + currentURIString);
            return DecodeOutcome.error("badurl");
          }
          try {
            currentURI = currentURI.resolve(WHITESPACE.matcher(location).replaceAll(""));
          } catch (IllegalArgumentException ignored) {
            log.info("Invalid redirect Location " + location + " from " + currentURIString);
            return DecodeOutcome.error("badurl");
          }
          continue;
        }

        if (responseCode != HttpServletResponse.SC_OK) {
          log.info("Unsuccessful return code " + responseCode + " from " + currentURIString);
          return DecodeOutcome.error("badurl");
        }
        long contentLength = connection.getContentLengthLong();
        if (contentLength == 0) {
          log.info("Empty content length: " + currentURIString);
          return DecodeOutcome.error(HttpServletResponse.SC_LENGTH_REQUIRED, "badimage");
        }
        if (contentLength > MAX_IMAGE_SIZE) {
          log.info("Too large: " + currentURIString);
          return DecodeOutcome.error(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
        }
        // Assume we'll only handle image/* content types
        String contentType = connection.getContentType();
        if (contentType != null && !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
          log.info("Wrong content type " + contentType + ": " + currentURIString);
          return DecodeOutcome.error(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, "badimage");
        }

        try (InputStream is = connection.getInputStream()) {
          log.info("Decoding " + currentURIString);
          return processStream(is);
        }
      } catch (IOException ioe) {
        log.info("Error " + ioe + " processing " + currentURIString);
        return DecodeOutcome.error("badurl");
      } finally {
        connection.disconnect();
      }
    }

  }

  private boolean isBlockedURL(String uriString) {
    return isBlockedURL(uriString, blockedURLSubstrings);
  }

  static boolean isBlockedURL(String uriString, Collection<String> blockedSubstrings) {
    if (!blockedSubstrings.isEmpty()) {
      String lowerURI = uriString.toLowerCase(Locale.ROOT);
      for (String substring : blockedSubstrings) {
        if (lowerURI.contains(substring.toLowerCase(Locale.ROOT))) {
          return true;
        }
      }
    }
    return false;
  }

  private static boolean isRedirect(int status) {
    return status == HttpServletResponse.SC_MOVED_PERMANENTLY ||
        status == HttpServletResponse.SC_MOVED_TEMPORARILY ||
        status == HttpServletResponse.SC_SEE_OTHER ||
        status == 307 ||
        status == 308;
  }

  static boolean isAllowedPort(String protocol, int port) {
    if (port == -1) {
      return true;
    }
    return ("http".equalsIgnoreCase(protocol) && port == 80) ||
        ("https".equalsIgnoreCase(protocol) && port == 443);
  }

  static URI buildNormalizedURI(String protocol, String normalizedHost, int port, URI originalURI)
      throws URISyntaxException {
    StringBuilder uri = new StringBuilder();
    uri.append(protocol).append("://");
    if (normalizedHost.indexOf(':') >= 0) {
      uri.append('[').append(normalizedHost).append(']');
    } else {
      uri.append(normalizedHost);
    }
    if (port != -1) {
      uri.append(':').append(port);
    }
    String rawPath = originalURI.getRawPath();
    if (rawPath != null) {
      uri.append(rawPath);
    }
    String rawQuery = originalURI.getRawQuery();
    if (rawQuery != null) {
      uri.append('?').append(rawQuery);
    }
    return new URI(uri.toString());
  }

  static String normalizeHost(String host) {
    if (host == null) {
      return null;
    }
    String normalized = host.trim();
    if (normalized.startsWith("[") && normalized.endsWith("]")) {
      normalized = normalized.substring(1, normalized.length() - 1);
    }
    // Reject trailing dots so the host validated in DNS matches what HttpURLConnection resolves
    if (normalized.isEmpty() || normalized.endsWith(".")) {
      return null;
    }
    return normalized.toLowerCase(Locale.ROOT);
  }

  private static InetAddress[] resolveAllowedAddresses(String host) {
    if ("localhost".equals(host) || host.endsWith(".localhost")) {
      return null;
    }
    InetAddress[] addresses;
    try {
      addresses = InetAddress.getAllByName(host);
    } catch (UnknownHostException e) {
      return null;
    }
    if (addresses.length == 0) {
      return null;
    }
    for (InetAddress address : addresses) {
      if (!isPublicAddress(address)) {
        return null;
      }
    }
    return addresses;
  }

  static boolean isAnyAddressBanned(DoSTracker tracker, String normalizedHost, InetAddress[] addresses) {
    Set<String> seen = addresses.length > 1 ? new HashSet<>(addresses.length) : null;
    for (InetAddress address : addresses) {
      String hostAddress = address.getHostAddress();
      if (hostAddress.equals(normalizedHost)) {
        continue;
      }
      if (seen != null && !seen.add(hostAddress)) {
        continue;
      }
      if (tracker.isBanned(hostAddress)) {
        return true;
      }
    }
    return false;
  }

  static boolean isPublicAddress(InetAddress address) {
    if (address.isAnyLocalAddress() ||
        address.isLoopbackAddress() ||
        address.isLinkLocalAddress() ||
        address.isSiteLocalAddress() ||
        address.isMulticastAddress()) {
      return false;
    }
    byte[] bytes = address.getAddress();
    if (bytes.length == 4) {
      int b0 = bytes[0] & 0xFF;
      int b1 = bytes[1] & 0xFF;
      int b2 = bytes[2] & 0xFF;
      // 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 192.0.0.0/24, 198.18.0.0/15, 240.0.0.0/4
      if (b0 == 0 ||
          (b0 == 100 && b1 >= 64 && b1 <= 127) ||
          (b0 == 192 && b1 == 0 && b2 == 0) ||
          (b0 == 198 && (b1 == 18 || b1 == 19)) ||
          b0 >= 240) {
        return false;
      }
    } else if (bytes.length == 16) {
      int b0 = bytes[0] & 0xFF;
      int b1 = bytes[1] & 0xFF;
      // Allow only global unicast (2000::/3), excluding 2002::/16 (6to4)
      if ((b0 & 0xE0) != 0x20 || (b0 == 0x20 && b1 == 0x02)) {
        return false;
      }
      if (b0 == 0x20 && b1 == 0x01) {
        int b2 = bytes[2] & 0xFF;
        int b3 = bytes[3] & 0xFF;
        int b4 = bytes[4] & 0xFF;
        int b5 = bytes[5] & 0xFF;
        // 2001::/32 (Teredo), 2001:db8::/32 (documentation), 2001:2::/48 (benchmarking),
        // 2001:10::/28 (ORCHID), 2001:20::/28 (ORCHIDv2)
        if ((b2 == 0x00 && b3 == 0x00) ||
            (b2 == 0x0D && b3 == 0xB8) ||
            (b2 == 0x00 && b3 == 0x02 && b4 == 0x00 && b5 == 0x00) ||
            (b2 == 0x00 && (b3 & 0xF0) == 0x10) ||
            (b2 == 0x00 && (b3 & 0xF0) == 0x20)) {
          return false;
        }
      }
    } else {
      return false;
    }
    return true;
  }

  private static byte[] decodeDataURI(URI uri) throws IOException {
    String uriString = uri.getSchemeSpecificPart();
    if (uriString == null || !uriString.toLowerCase(Locale.ROOT).startsWith("image/")) {
      throw new IOException("Unsupported data URI MIME type");
    }
    int base64Start = uriString.indexOf(BASE64_TOKEN);
    if (base64Start < 0) {
      throw new IOException("Unsupported data URI encoding");
    }
    String base64Data = uriString.substring(base64Start + BASE64_TOKEN.length());
    if (base64Data.length() > MAX_BASE64_LENGTH) {
      throw new IllegalArgumentException("Data URI exceeds maximum size");
    }
    try {
      return Base64.getDecoder().decode(base64Data);
    } catch (IllegalArgumentException iae) {
      throw new IOException("Invalid base64 data URI", iae);
    }
  }

  @Override
  protected void doPost(HttpServletRequest request, HttpServletResponse response)
      throws ServletException, IOException {
    Collection<Part> parts;
    try {
      parts = request.getParts();
    } catch (Exception e) {
      // Includes IOException, InvalidContentTypeException, other parsing IllegalStateException
      log.info(e.toString());
      errorResponse(request, response, "badimage");
      return;
    }
    Part fileUploadPart = null;
    Part fallbackPart = null;
    for (Part part : parts) {
      if (part.getSubmittedFileName() != null) {
        fileUploadPart = part;
        break;
      }
      if (fallbackPart == null && "f".equals(part.getName())) {
        fallbackPart = part;
      }
    }
    if (fileUploadPart == null) {
      fileUploadPart = fallbackPart;
    }
    if (fileUploadPart == null) {
      log.info("File upload was not multipart");
      errorResponse(request, response, "badimage");
      return;
    }
    if (fileUploadPart.getSize() > MAX_IMAGE_SIZE) {
      log.info("Uploaded file exceeds maximum image size");
      errorResponse(request, response, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
      return;
    }
    byte[] uploadBytes;
    try (InputStream is = fileUploadPart.getInputStream()) {
      uploadBytes = ByteStreams.toByteArray(ByteStreams.limit(is, MAX_IMAGE_SIZE + 1));
    }
    if (uploadBytes.length > MAX_IMAGE_SIZE) {
      log.info("Uploaded file exceeds maximum image size");
      errorResponse(request, response, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
      return;
    }
    log.info("Decoding uploaded file " + fileUploadPart.getSubmittedFileName());
    executeWithTimeout(() -> {
      try (InputStream is = new ByteArrayInputStream(uploadBytes)) {
        return processStream(is);
      }
    }, request, response);
  }

  void executeWithTimeout(Callable<DecodeOutcome> task,
                          HttpServletRequest request,
                          HttpServletResponse response) throws ServletException, IOException {
    Future<DecodeOutcome> future;
    try {
      future = executorService.submit(task);
    } catch (RejectedExecutionException ree) {
      writePlainMessage(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Server busy");
      return;
    }

    DecodeOutcome outcome;
    try {
      outcome = future.get(timeoutSec, TimeUnit.SECONDS);
    } catch (TimeoutException e) {
      future.cancel(true);
      writePlainMessage(response, HttpServletResponse.SC_REQUEST_TIMEOUT, "Request took too long");
      return;
    } catch (InterruptedException e) {
      future.cancel(true);
      Thread.currentThread().interrupt();
      writePlainMessage(response, HttpServletResponse.SC_REQUEST_TIMEOUT, "Request took too long");
      return;
    } catch (ExecutionException e) {
      Throwable cause = e.getCause();
      if (cause instanceof ServletException) {
        throw (ServletException) cause;
      }
      if (cause instanceof IOException) {
        throw (IOException) cause;
      }
      throw new ServletException(cause);
    }

    writeOutcome(outcome, request, response);
  }

  private static void writePlainMessage(HttpServletResponse response,
                                        int status,
                                        String message) throws IOException {
    response.setStatus(status);
    response.setContentType(MediaType.PLAIN_TEXT_UTF_8.toString());
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response.getWriter().write(message);
  }

  private static void writeOutcome(DecodeOutcome outcome,
                                   HttpServletRequest request,
                                   HttpServletResponse response) throws ServletException, IOException {
    if (outcome == null) {
      writePlainMessage(response, HttpServletResponse.SC_REQUEST_TIMEOUT, "Request took too long");
      return;
    }
    if (outcome.getErrorKey() != null) {
      errorResponse(request, response, outcome.getErrorStatus(), outcome.getErrorKey());
      return;
    }
    Collection<Result> results = outcome.getResults();
    String fullParameter = request.getParameter("full");
    boolean minimalOutput = fullParameter != null && !Boolean.parseBoolean(fullParameter);
    if (minimalOutput) {
      response.setContentType(MediaType.PLAIN_TEXT_UTF_8.toString());
      response.setCharacterEncoding(StandardCharsets.UTF_8.name());
      try (Writer out = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8)) {
        for (Result result : results) {
          out.write(result.getText());
          out.write('\n');
        }
      }
    } else {
      request.setAttribute("results", results);
      request.getRequestDispatcher("decoderesult.jspx").forward(request, response);
    }
  }

  static DecodeOutcome processStream(InputStream is) throws ServletException {

    CountingInputStream counting = new CountingInputStream(ByteStreams.limit(is, MAX_IMAGE_SIZE + 1));
    BufferedImage image;
    try (ImageInputStream iis = ImageIO.createImageInputStream(counting)) {
      if (iis == null) {
        return DecodeOutcome.error("badimage");
      }
      Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
      if (!readers.hasNext()) {
        return DecodeOutcome.error("badimage");
      }
      ImageReader reader = readers.next();
      try {
        reader.setInput(iis, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if (counting.getCount() > MAX_IMAGE_SIZE) {
          log.info("Stream exceeds maximum image size");
          return DecodeOutcome.error(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
        }
        if (height <= 1 || width <= 1) {
          log.info("Dimensions too small: " + width + 'x' + height);
          return DecodeOutcome.error("badimage");
        }
        if ((long) height * width > MAX_PIXELS) {
          log.info("Dimensions too large: " + width + 'x' + height);
          return DecodeOutcome.error(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
        }
        image = reader.read(0);
      } finally {
        reader.dispose();
      }
    } catch (Exception e) {
      if (counting.getCount() > MAX_IMAGE_SIZE) {
        log.info("Stream exceeds maximum image size");
        return DecodeOutcome.error(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
      }
      // Many possible failures from JAI, so just catch anything as a failure
      log.info(e.toString());
      return DecodeOutcome.error("badimage");
    }
    if (counting.getCount() > MAX_IMAGE_SIZE) {
      if (image != null) {
        image.flush();
      }
      log.info("Stream exceeds maximum image size");
      return DecodeOutcome.error(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "badimage");
    }
    if (image == null) {
      return DecodeOutcome.error("badimage");
    }
    try {
      return processImage(image);
    } finally {
      image.flush();
    }
  }

  private static DecodeOutcome processImage(BufferedImage image) throws ServletException {

    LuminanceSource source = new BufferedImageLuminanceSource(image);
    BinaryBitmap bitmap = new BinaryBitmap(new GlobalHistogramBinarizer(source));
    Collection<Result> results = new ArrayList<>(1);

    try {

      Reader reader = new MultiFormatReader();
      ReaderException savedException = null;
      try {
        // Look for multiple barcodes
        MultipleBarcodeReader multiReader = new GenericMultipleBarcodeReader(reader);
        Result[] theResults = multiReader.decodeMultiple(bitmap, HINTS);
        if (theResults != null) {
          results.addAll(Arrays.asList(theResults));
        }
      } catch (ReaderException re) {
        savedException = re;
      }

      if (results.isEmpty() && !Thread.currentThread().isInterrupted()) {
        try {
          // Look for pure barcode
          Result theResult = reader.decode(bitmap, HINTS_PURE);
          if (theResult != null) {
            results.add(theResult);
          }
        } catch (ReaderException re) {
          savedException = re;
        }
      }

      if (results.isEmpty() && !Thread.currentThread().isInterrupted()) {
        try {
          // Look for normal barcode in photo
          Result theResult = reader.decode(bitmap, HINTS);
          if (theResult != null) {
            results.add(theResult);
          }
        } catch (ReaderException re) {
          savedException = re;
        }
      }

      if (results.isEmpty() && !Thread.currentThread().isInterrupted()) {
        try {
          // Try again with other binarizer
          BinaryBitmap hybridBitmap = new BinaryBitmap(new HybridBinarizer(source));
          Result theResult = reader.decode(hybridBitmap, HINTS);
          if (theResult != null) {
            results.add(theResult);
          }
        } catch (ReaderException re) {
          savedException = re;
        }
      }

      if (Thread.currentThread().isInterrupted()) {
        return null;
      }

      if (results.isEmpty()) {
        if (savedException instanceof FormatException || savedException instanceof ChecksumException) {
          return DecodeOutcome.error("format");
        }
        return DecodeOutcome.error("notfound");
      }

    } catch (RuntimeException re) {
      // Call out unexpected errors in the log clearly
      log.log(Level.WARNING, "Unexpected exception from library", re);
      throw new ServletException(re);
    }

    return DecodeOutcome.success(results);
  }

  private static void errorResponse(HttpServletRequest request,
                                    HttpServletResponse response,
                                    String key) throws ServletException, IOException {
    errorResponse(request, response, HttpServletResponse.SC_BAD_REQUEST, key);
  }

  private static void errorResponse(HttpServletRequest request,
                                    HttpServletResponse response,
                                    int httpStatus,
                                    String key) throws ServletException, IOException {
    Locale locale = request.getLocale();
    if (locale == null) {
      locale = Locale.ENGLISH;
    }
    ResourceBundle bundle = ResourceBundle.getBundle("Strings", locale);
    String title = bundle.getString("response.error." + key + ".title");
    String text = bundle.getString("response.error." + key + ".text");
    request.setAttribute("title", title);
    request.setAttribute("text", text);
    RequestDispatcher dispatcher = request.getRequestDispatcher("response.jspx");
    if (dispatcher == null) {
      log.warning("Can't obtain RequestDispatcher");
    } else {
      response.setStatus(httpStatus);
      dispatcher.forward(request, response);
    }
  }

  static final class DecodeOutcome {
    private final Collection<Result> results;
    private final int errorStatus;
    private final String errorKey;

    private DecodeOutcome(Collection<Result> results, int errorStatus, String errorKey) {
      this.results = results;
      this.errorStatus = errorStatus;
      this.errorKey = errorKey;
    }

    static DecodeOutcome success(Collection<Result> results) {
      return new DecodeOutcome(results, HttpServletResponse.SC_OK, null);
    }

    static DecodeOutcome error(String key) {
      return new DecodeOutcome(null, HttpServletResponse.SC_BAD_REQUEST, key);
    }

    static DecodeOutcome error(int httpStatus, String key) {
      return new DecodeOutcome(null, httpStatus, key);
    }

    Collection<Result> getResults() {
      return results;
    }

    int getErrorStatus() {
      return errorStatus;
    }

    String getErrorKey() {
      return errorKey;
    }
  }

}
