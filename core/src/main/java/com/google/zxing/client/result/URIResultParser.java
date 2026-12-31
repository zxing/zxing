/*
 * Copyright 2007 ZXing authors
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

package com.google.zxing.client.result;

import com.google.zxing.Result;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Tries to parse results that are a URI of some kind.
 * 
 * @author Sean Owen
 */
public final class URIResultParser extends ResultParser {

  private static final Pattern ALLOWED_URI_CHARS_PATTERN =
      Pattern.compile("[-._~:/?#\\[\\]@!$&'()*+,;=%A-Za-z0-9]+");
  // See http://www.ietf.org/rfc/rfc2396.txt
  private static final Pattern URL_WITH_PROTOCOL_PATTERN = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]+:");
  private static final Pattern URL_WITHOUT_PROTOCOL_PATTERN = Pattern.compile(
      "([a-zA-Z0-9\\-]+\\.){1,6}[a-zA-Z]{2,}" + // host name elements; allow up to say 6 domain elements
      "(:\\d{1,5})?" + // maybe port
      "(/|\\?|$)"); // query, path or nothing

  @Override
  public URIParsedResult parse(Result result) {
    String rawText = getMassagedText(result).trim();
    // We specifically handle the odd "URL" scheme here for simplicity and add "URI" for fun
    // Assume anything starting this way really means to be a URI
    if (rawText.startsWith("URL:") || rawText.startsWith("URI:")) {
      String uri = rawText.substring(4).trim();
      URIParsedResult parsed = new URIParsedResult(uri, null);
      if (isPossiblyMaliciousURI(uri) || isPossiblyMaliciousURI(parsed.getURI())) {
        return null;
      }
      return parsed;
    }
    // Don't let rejected MEBKM:/URLTO: payloads fall through from their dedicated parsers
    // and be misparsed as generic URIs with scheme "MEBKM" or "URLTO".
    if (rawText.startsWith("MEBKM:") || rawText.startsWith("URLTO:") || rawText.startsWith("urlto:")) {
      return null;
    }
    if (!isBasicallyValidURI(rawText) || isPossiblyMaliciousURI(rawText)) {
      return null;
    }
    URIParsedResult parsed = new URIParsedResult(rawText, null);
    if (isPossiblyMaliciousURI(parsed.getURI())) {
      return null;
    }
    return parsed;
  }

  /**
   * @return true if the URI contains suspicious patterns that may suggest it intends to
   *  mislead the user about its true nature. At the moment this looks for the presence
   *  of user/password syntax in the host/authority portion of a URI which may be used
   *  in attempts to make the URI's host appear to be other than it is. Example:
   *  http://yourbank.com@phisher.com  This URI connects to phisher.com but may appear
   *  to connect to yourbank.com at first glance.
   */
  static boolean isPossiblyMaliciousURI(String uri) {
    return !ALLOWED_URI_CHARS_PATTERN.matcher(uri).matches() || containsUserInHost(uri);
  }

  /**
   * Drops URLs whose authority contains userinfo, which may mislead the user about
   * the true host, for example http://yourbank.com@phisher.example or the
   * scheme-less yourbank.com@phisher.example. Returns null if no URL remains.
   */
  static String[] removeURLsWithUserInHost(String[] urls) {
    if (urls == null) {
      return null;
    }
    List<String> result = new ArrayList<>(urls.length);
    for (String url : urls) {
      if (url != null && !hasUserInHost(url)) {
        result.add(url);
      }
    }
    return result.isEmpty() ? null : result.toArray(EMPTY_STR_ARRAY);
  }

  private static boolean hasUserInHost(String uri) {
    int length = uri.length();
    int start = 0;
    while (start < length && uri.charAt(start) <= ' ') {
      start++;
    }
    if (start >= length) {
      return false;
    }
    int authorityStart;
    if (isSlash(uri.charAt(start))) {
      int next = start + 1;
      while (next < length && isTabOrNewline(uri.charAt(next))) {
        next++;
      }
      if (next >= length || !isSlash(uri.charAt(next))) {
        return false;
      }
      authorityStart = skipAuthorityPrefix(uri, next + 1);
    } else {
      authorityStart = -1;
      for (int i = start; i < length; i++) {
        char c = uri.charAt(i);
        if (c == '@') {
          return true;
        }
        if (c == '/' || c == '?' || c == '#') {
          return false;
        }
        if (c == ':') {
          authorityStart = skipAuthorityPrefix(uri, i + 1);
          break;
        }
      }
      if (authorityStart < 0) {
        return false;
      }
    }
    for (int i = authorityStart; i < length; i++) {
      char c = uri.charAt(i);
      if (c == '@') {
        return true;
      }
      if (c == '/' || c == '?' || c == '#') {
        return false;
      }
    }
    return false;
  }

  private static boolean isSlash(char c) {
    return c == '/' || c == '\\';
  }

  private static boolean isTabOrNewline(char c) {
    return c == '\t' || c == '\n' || c == '\r';
  }

  private static int skipAuthorityPrefix(String uri, int index) {
    int length = uri.length();
    while (index < length && (isSlash(uri.charAt(index)) || isTabOrNewline(uri.charAt(index)))) {
      index++;
    }
    return index;
  }

  /**
   * Checks for userinfo ({@code @}) in the authority component of a URI using a single linear
   * forward scan. Starts after the scheme {@code :} and any consecutive {@code /}, stopping at
   * the first {@code /}, {@code ?}, or {@code #} so {@code @} in paths, queries, or fragments
   * (such as {@code otpauth://totp/Issuer:user@example.com?secret=...}) is allowed. Rejects any
   * {@code @} in a hierarchical authority ({@code :/} or {@code ://}) or before the scheme colon,
   * and any non-empty userinfo before {@code @} in non-slash form.
   */
  private static boolean containsUserInHost(String uri) {
    int length = uri.length();
    int colon = -1;
    for (int i = 0; i < length; i++) {
      char c = uri.charAt(i);
      if (c == ':') {
        colon = i;
        break;
      }
      if (c == '@') {
        return true;
      }
      if (c == '/' || c == '?' || c == '#') {
        return false;
      }
    }
    if (colon < 0) {
      return false;
    }
    int authorityStart = colon + 1;
    while (authorityStart < length && uri.charAt(authorityStart) == '/') {
      authorityStart++;
    }
    boolean hasSlash = authorityStart > colon + 1;
    for (int i = authorityStart; i < length; i++) {
      char c = uri.charAt(i);
      if (c == '/' || c == '?' || c == '#') {
        return false;
      }
      if (c == '@' && (hasSlash || i > authorityStart)) {
        return true;
      }
    }
    return false;
  }

  static boolean isBasicallyValidURI(String uri) {
    if (uri.contains(" ")) {
      // Quick hack check for a common case
      return false;
    }
    // Anchor at the start. find() rescans from every position, which is quadratic on long
    // input that has no match at the start; lookingAt() matches only a prefix.
    if (URL_WITH_PROTOCOL_PATTERN.matcher(uri).lookingAt()) {
      return true;
    }
    return URL_WITHOUT_PROTOCOL_PATTERN.matcher(uri).lookingAt();
  }

}
