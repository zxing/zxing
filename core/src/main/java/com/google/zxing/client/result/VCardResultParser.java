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

package com.google.zxing.client.result;

import com.google.zxing.Result;

import java.io.ByteArrayOutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses contact information formatted according to the VCard (2.1) format. This is not a complete
 * implementation but should parse information as commonly encoded in 2D barcodes.
 *
 * @author Sean Owen
 */
public final class VCardResultParser extends ResultParser {

  private static final Pattern BEGIN_VCARD = Pattern.compile("BEGIN:VCARD", Pattern.CASE_INSENSITIVE);
  private static final Pattern VCARD_LIKE_DATE = Pattern.compile("\\d{4}-?\\d{2}-?\\d{2}");
  private static final Pattern VCARD_ESCAPES = Pattern.compile("\\\\([,;\\\\nN])");
  private static final Pattern VCARD_ESCAPES_OR_SEMICOLONS = Pattern.compile("\\\\([,;\\\\nN])|;+");
  private static final Pattern EQUALS = Pattern.compile("=");
  private static final Pattern QP_ESCAPES_OR_SEMICOLONS = Pattern.compile("\\\\([;\\\\])|;+");
  private static final Pattern QP_SEMICOLON_ESCAPES = Pattern.compile("\\\\([;\\\\])");
  private static final Pattern QP_COMMA_ESCAPES = Pattern.compile("\\\\([,\\\\])");
  private static final Pattern SEMICOLON_OR_COMMA = Pattern.compile("[;,]");

  static final class Property {
    final String name;
    final List<String> metadata;
    final String rawValue;
    final boolean quotedPrintable;
    final String quotedPrintableCharset;
    final String valueType;

    Property(String name,
             List<String> metadata,
             String rawValue,
             boolean quotedPrintable,
             String quotedPrintableCharset,
             String valueType) {
      this.name = name;
      this.metadata = metadata;
      this.rawValue = rawValue;
      this.quotedPrintable = quotedPrintable;
      this.quotedPrintableCharset = quotedPrintableCharset;
      this.valueType = valueType;
    }
  }

  private static final class Header {
    final String name;
    final String metadataString;
    final int valueStart;

    Header(String name, String metadataString, int valueStart) {
      this.name = name;
      this.metadataString = metadataString;
      this.valueStart = valueStart;
    }
  }

  @Override
  public AddressBookParsedResult parse(Result result) {
    // Although we should insist on the raw text ending with "END:VCARD", there's no reason
    // to throw out everything else we parsed just because this was omitted. In fact, Eclair
    // is doing just that, and we can't parse its contacts without this leniency.
    String rawText = getMassagedText(result);
    Matcher m = BEGIN_VCARD.matcher(rawText);
    if (!m.find() || m.start() != 0) {
      return null;
    }
    List<Property> properties = parseProperties(rawText);
    List<List<String>> names = matchVCardPrefixedField("FN", properties, true, false);
    if (names == null) {
      // If no display names found, look for regular name fields and format them
      names = parseNames(properties);
    }
    String[] nicknames = parseNicknames(properties);
    List<List<String>> phoneNumbers = matchVCardPrefixedField("TEL", properties, true, false);
    List<List<String>> emails = matchVCardPrefixedField("EMAIL", properties, true, false);
    List<String> note = matchSingleVCardPrefixedField("NOTE", properties, false, false);
    List<List<String>> addresses = matchVCardPrefixedField("ADR", properties, true, true);
    List<String> org = matchSingleVCardPrefixedField("ORG", properties, true, true);
    List<String> birthday = matchSingleVCardPrefixedField("BDAY", properties, true, false);
    if (birthday != null && !isLikeVCardDate(birthday.get(0))) {
      birthday = null;
    }
    List<String> title = matchSingleVCardPrefixedField("TITLE", properties, true, false);
    List<List<String>> urls = matchVCardPrefixedField("URL", properties, true, false);
    List<String> instantMessenger = matchSingleVCardPrefixedField("IMPP", properties, true, false);
    List<String> geoString = matchSingleVCardPrefixedField("GEO", properties, true, false);
    String[] geo = geoString == null ? null : SEMICOLON_OR_COMMA.split(geoString.get(0));
    if (geo != null && geo.length != 2) {
      geo = null;
    }
    return new AddressBookParsedResult(toPrimaryValues(names),
                                       nicknames,
                                       null,
                                       toPrimaryValues(phoneNumbers),
                                       toTypes(phoneNumbers),
                                       toPrimaryValues(emails),
                                       toTypes(emails),
                                       toPrimaryValue(instantMessenger),
                                       toPrimaryValue(note),
                                       toPrimaryValues(addresses),
                                       toTypes(addresses),
                                       toPrimaryValue(org),
                                       toPrimaryValue(birthday),
                                       toPrimaryValue(title),
                                       URIResultParser.removeURLsWithUserInHost(toPrimaryValues(urls)),
                                       geo);
  }

  /**
   * Parses vCard / iCalendar content into logical properties in a single pass, handling both
   * RFC folding ({@code \r?\n[ \t]}) and Quoted-Printable soft line breaks ({@code =\r?\n})
   * so continuation lines cannot be misparsed as top-level properties.
   */
  static List<Property> parseProperties(String rawText) {
    List<Property> properties = new ArrayList<>();
    int max = rawText.length();
    int i = 0;
    while (i < max) {
      int nl = rawText.indexOf('\n', i);
      int lineEnd = nl < 0 ? max : nl;
      int contentEnd = (lineEnd > i && rawText.charAt(lineEnd - 1) == '\r') ? lineEnd - 1 : lineEnd;
      int nextLineStart = nl < 0 ? max : nl + 1;

      String headerSource = rawText;
      int headerStart = i;
      int headerEnd = contentEnd;
      Header header = parseHeader(headerSource, headerStart, headerEnd);
      if (header == null) {
        if (canBeFoldedHeader(rawText, i, contentEnd) &&
            nextLineStart < max && isFoldWhitespace(rawText.charAt(nextLineStart))) {
          StringBuilder unfolded = new StringBuilder();
          unfolded.append(rawText, i, contentEnd);
          int pos = nextLineStart;
          while (pos < max && isFoldWhitespace(rawText.charAt(pos))) {
            int segStart = pos + 1;
            int segNl = rawText.indexOf('\n', segStart);
            int segEnd = segNl < 0 ? max : segNl;
            int segContentEnd = (segEnd > segStart && rawText.charAt(segEnd - 1) == '\r') ? segEnd - 1 : segEnd;
            unfolded.append(rawText, segStart, segContentEnd);
            pos = segNl < 0 ? max : segNl + 1;
            int segColon = rawText.indexOf(':', segStart);
            if (segColon >= 0 && segColon < segContentEnd) {
              headerSource = unfolded.toString();
              headerStart = 0;
              headerEnd = headerSource.length();
              header = parseHeader(headerSource, headerStart, headerEnd);
              if (header != null) {
                break;
              }
            }
          }
          nextLineStart = pos;
        }
        if (header == null) {
          i = nextLineStart;
          continue;
        }
      }

      List<String> metadata = null;
      boolean quotedPrintable = false;
      String quotedPrintableCharset = null;
      String valueType = null;
      if (header.metadataString != null) {
        for (String metadatum : splitParameters(header.metadataString)) {
          String[] metadatumTokens = EQUALS.split(metadatum, 2);
          if (metadatumTokens.length == 1) {
            // vCard 2.1 allows bare "QUOTED-PRINTABLE" without "ENCODING="
            if ("QUOTED-PRINTABLE".equalsIgnoreCase(metadatum)) {
              quotedPrintable = true;
              continue;
            }
          } else {
            String key = metadatumTokens[0];
            String value = metadatumTokens[1];
            if ("ENCODING".equalsIgnoreCase(key) && "QUOTED-PRINTABLE".equalsIgnoreCase(value)) {
              quotedPrintable = true;
            } else if ("CHARSET".equalsIgnoreCase(key)) {
              quotedPrintableCharset = value;
            } else if ("VALUE".equalsIgnoreCase(key)) {
              valueType = value;
            }
          }
          if (metadata == null) {
            metadata = new ArrayList<>(1);
          }
          metadata.add(metadatum);
        }
      }

      String rawValue;
      int pos = nextLineStart;
      if (!quotedPrintable) {
        if (pos < max && isFoldWhitespace(rawText.charAt(pos))) {
          StringBuilder valueBuf = new StringBuilder();
          valueBuf.append(headerSource, header.valueStart, headerEnd);
          while (pos < max && isFoldWhitespace(rawText.charAt(pos))) {
            int segStart = pos + 1;
            int segNl = rawText.indexOf('\n', segStart);
            int segEnd = segNl < 0 ? max : segNl;
            int segContentEnd = (segEnd > segStart && rawText.charAt(segEnd - 1) == '\r') ? segEnd - 1 : segEnd;
            valueBuf.append(rawText, segStart, segContentEnd);
            pos = segNl < 0 ? max : segNl + 1;
          }
          rawValue = valueBuf.toString();
        } else {
          rawValue = headerSource.substring(header.valueStart, headerEnd);
        }
      } else {
        int segStart = header.valueStart;
        int segContentEnd = headerEnd;
        String segSource = headerSource;
        boolean hasContinuation = pos < max &&
            ((segContentEnd > segStart && segSource.charAt(segContentEnd - 1) == '=') ||
             isFoldWhitespace(rawText.charAt(pos)));
        if (!hasContinuation) {
          rawValue = segSource.substring(segStart, segContentEnd);
        } else {
          StringBuilder valueBuf = new StringBuilder();
          valueBuf.append(segSource, segStart, segContentEnd);
          while (pos < max) {
            boolean softBreak = segContentEnd > segStart && segSource.charAt(segContentEnd - 1) == '=';
            boolean fold = isFoldWhitespace(rawText.charAt(pos));
            if (!softBreak && !fold) {
              break;
            }
            int segNl = rawText.indexOf('\n', pos);
            int segEnd = segNl < 0 ? max : segNl;
            segSource = rawText;
            segStart = pos;
            segContentEnd = (segEnd > segStart && rawText.charAt(segEnd - 1) == '\r') ? segEnd - 1 : segEnd;
            valueBuf.append('\n');
            valueBuf.append(rawText, segStart, segContentEnd);
            pos = segNl < 0 ? max : segNl + 1;
          }
          rawValue = valueBuf.toString();
        }
      }

      properties.add(new Property(header.name, metadata, rawValue,
                                  quotedPrintable, quotedPrintableCharset, valueType));
      i = pos;
    }
    return properties;
  }

  private static Header parseHeader(String line, int start, int end) {
    // RFC 6350 section 3.3 allows an optional group followed by a dot before the property name.
    int p = start;
    while (p < end && isNameChar(line.charAt(p))) {
      p++;
    }
    if (p == start || p >= end) {
      return null;
    }
    int nameStart = start;
    if (line.charAt(p) == '.') {
      p++;
      nameStart = p;
      while (p < end && isNameChar(line.charAt(p))) {
        p++;
      }
      if (p == nameStart || p >= end) {
        return null;
      }
    }
    String name = line.substring(nameStart, p);
    char sep = line.charAt(p);
    if (sep == ':') {
      return new Header(name, null, p + 1);
    }
    if (sep != ';') {
      return null;
    }
    int colon = findHeaderColon(line, p + 1, end);
    if (colon < 0) {
      return null;
    }
    return new Header(name, line.substring(p + 1, colon), colon + 1);
  }

  // Find the colon separating parameters from the value. A parameter value may be a quoted string
  // containing a colon (RFC 5545, RFC 6350); any quote that doesn't enclose a whole value is literal.
  private static int findHeaderColon(String line, int start, int end) {
    for (int j = start; j < end; j++) {
      char c = line.charAt(j);
      if (c == ':') {
        return j;
      }
      if (c == '"' && j > start && (line.charAt(j - 1) == '=' || line.charAt(j - 1) == ',')) {
        int close = line.indexOf('"', j + 1);
        if (close >= 0 && close + 1 < end) {
          char after = line.charAt(close + 1);
          if (after == ';' || after == ',' || after == ':') {
            j = close;
          }
        }
      }
    }
    return -1;
  }

  private static boolean canBeFoldedHeader(String line, int start, int end) {
    int p = start;
    while (p < end && isNameChar(line.charAt(p))) {
      p++;
    }
    if (p == start) {
      return false;
    }
    if (p == end) {
      return true;
    }
    if (line.charAt(p) == '.') {
      p++;
      int nameStart = p;
      while (p < end && isNameChar(line.charAt(p))) {
        p++;
      }
      if (p == end) {
        return true;
      }
      if (p == nameStart) {
        return false;
      }
    }
    return line.charAt(p) == ';';
  }

  private static boolean isNameChar(char c) {
    return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-';
  }

  private static boolean isFoldWhitespace(char c) {
    return c == ' ' || c == '\t';
  }

  static List<List<String>> matchVCardPrefixedField(CharSequence prefix,
                                                    List<Property> properties,
                                                    boolean trim,
                                                    boolean parseFieldDivider) {
    List<List<String>> matches = null;
    String target = prefix.toString();
    for (Property prop : properties) {
      if (!target.equalsIgnoreCase(prop.name)) {
        continue;
      }
      String element = decodeProperty(prop, trim, parseFieldDivider);
      if (element == null) {
        continue;
      }
      if (matches == null) {
        matches = new ArrayList<>(1);
      }
      matches.add(toMatchList(element, prop.metadata));
    }
    return matches;
  }

  private static List<String> toMatchList(String element, List<String> metadata) {
    if (metadata == null) {
      List<String> match = new ArrayList<>(1);
      match.add(element);
      return match;
    }
    List<String> match = new ArrayList<>(metadata.size() + 1);
    match.add(element);
    match.addAll(metadata);
    return match;
  }

  private static String decodeProperty(Property prop, boolean trim, boolean parseFieldDivider) {
    String element = prop.rawValue;
    if (trim) {
      element = element.trim();
    }
    if (element.isEmpty()) {
      return null;
    }
    if (prop.quotedPrintable) {
      element = decodeQuotedPrintable(element, prop.quotedPrintableCharset);
      if (parseFieldDivider) {
        element = unescape(element, QP_ESCAPES_OR_SEMICOLONS).trim();
      }
    } else if (parseFieldDivider) {
      element = unescape(element, VCARD_ESCAPES_OR_SEMICOLONS).trim();
    } else {
      element = unescape(element, VCARD_ESCAPES);
    }
    // Only handle VALUE=uri specially
    if ("uri".equalsIgnoreCase(prop.valueType) &&
        !"URL".equalsIgnoreCase(prop.name) &&
        !"IMPP".equalsIgnoreCase(prop.name)) {
      // Don't actually support dereferencing URIs, but use scheme-specific part not URI
      // as value, to support opaque URIs like tel:, mailto:, and geo:
      try {
        URI uri = URI.create(element);
        if (uri.isOpaque()) {
          element = uri.getSchemeSpecificPart();
        }
      } catch (IllegalArgumentException iae) {
        // ignore
      }
    }
    return element.isEmpty() ? null : element;
  }

  // Split parameters at each ";" that is not inside a quoted value, and remove the quotes.
  // This must agree with findHeaderColon on which quotes enclose a value.
  private static List<String> splitParameters(String parameters) {
    List<String> result = new ArrayList<>(1);
    StringBuilder parameter = new StringBuilder();
    for (int i = 0; i < parameters.length(); i++) {
      char c = parameters.charAt(i);
      if (c == ';') {
        result.add(parameter.toString());
        parameter.setLength(0);
        continue;
      }
      if (c == '"' && i > 0 && (parameters.charAt(i - 1) == '=' || parameters.charAt(i - 1) == ',')) {
        int close = parameters.indexOf('"', i + 1);
        if (close >= 0 &&
            (close + 1 == parameters.length() ||
             parameters.charAt(close + 1) == ';' ||
             parameters.charAt(close + 1) == ',')) {
          parameter.append(parameters, i + 1, close);
          i = close;
          continue;
        }
      }
      parameter.append(c);
    }
    result.add(parameter.toString());
    // Ignore trailing empty parameters
    while (!result.isEmpty() && result.get(result.size() - 1).isEmpty()) {
      result.remove(result.size() - 1);
    }
    return result;
  }

  // Decode escapes (and ";" field dividers when requested) in one pass, so that an escaped backslash
  // followed by "n" or ";" is not misread
  private static String unescape(String value, Pattern pattern) {
    Matcher matcher = pattern.matcher(value);
    if (!matcher.find()) {
      return value;
    }
    StringBuilder result = new StringBuilder(value.length());
    int last = 0;
    do {
      result.append(value, last, matcher.start());
      String escapedGroup = matcher.group(1);
      if (escapedGroup == null) {
        result.append('\n');
      } else {
        char escaped = escapedGroup.charAt(0);
        result.append(escaped == 'n' || escaped == 'N' ? '\n' : escaped);
      }
      last = matcher.end();
    } while (matcher.find());
    result.append(value, last, value.length());
    return result.toString();
  }

  private static String decodeQuotedPrintable(CharSequence value, String charset) {
    int length = value.length();
    StringBuilder result = new StringBuilder(length);
    ByteArrayOutputStream fragmentBuffer = new ByteArrayOutputStream();
    for (int i = 0; i < length; i++) {
      char c = value.charAt(i);
      switch (c) {
        case '\r':
        case '\n':
          break;
        case '=':
          if (i < length - 2) {
            char nextChar = value.charAt(i + 1);
            if (nextChar != '\r' && nextChar != '\n') {
              char nextNextChar = value.charAt(i + 2);
              int firstDigit = parseHexDigit(nextChar);
              int secondDigit = parseHexDigit(nextNextChar);
              if (firstDigit >= 0 && secondDigit >= 0) {
                fragmentBuffer.write((firstDigit << 4) + secondDigit);
              } // else ignore it, assume it was incorrectly encoded
              i += 2;
            }
          }
          break;
        default:
          maybeAppendFragment(fragmentBuffer, charset, result);
          result.append(c);
      }
    }
    maybeAppendFragment(fragmentBuffer, charset, result);
    return result.toString();
  }

  private static void maybeAppendFragment(ByteArrayOutputStream fragmentBuffer,
                                          String charset,
                                          StringBuilder result) {
    if (fragmentBuffer.size() > 0) {
      byte[] fragmentBytes = fragmentBuffer.toByteArray();
      String fragment;
      if (charset == null) {
        fragment = new String(fragmentBytes, StandardCharsets.UTF_8);
      } else {
        try {
          fragment = new String(fragmentBytes, charset);
        } catch (UnsupportedEncodingException e) {
          fragment = new String(fragmentBytes, StandardCharsets.UTF_8);
        }
      }
      fragmentBuffer.reset();
      result.append(fragment);
    }
  }

  static List<String> matchSingleVCardPrefixedField(CharSequence prefix,
                                                    List<Property> properties,
                                                    boolean trim,
                                                    boolean parseFieldDivider) {
    String target = prefix.toString();
    for (Property prop : properties) {
      if (!target.equalsIgnoreCase(prop.name)) {
        continue;
      }
      String element = decodeProperty(prop, trim, parseFieldDivider);
      if (element != null) {
        return toMatchList(element, prop.metadata);
      }
    }
    return null;
  }
  
  private static String toPrimaryValue(List<String> list) {
    return list == null || list.isEmpty() ? null : list.get(0);
  }
  
  private static String[] toPrimaryValues(Collection<List<String>> lists) {
    if (lists == null || lists.isEmpty()) {
      return null;
    }
    List<String> result = new ArrayList<>(lists.size());
    for (List<String> list : lists) {
      String value = list.get(0);
      if (value != null && !value.isEmpty()) {
        result.add(value);
      }
    }
    return result.toArray(EMPTY_STR_ARRAY);
  }
  
  private static String[] toTypes(Collection<List<String>> lists) {
    if (lists == null || lists.isEmpty()) {
      return null;
    }
    List<String> result = new ArrayList<>(lists.size());
    for (List<String> list : lists) {
      String value = list.get(0);
      if (value != null && !value.isEmpty()) {
        String type = null;
        for (int i = 1; i < list.size(); i++) {
          String metadatum = list.get(i);
          int equals = metadatum.indexOf('=');
          if (equals < 0) {
            // take the whole thing as a usable label
            type = metadatum;
            break;
          }
          if ("TYPE".equalsIgnoreCase(metadatum.substring(0, equals))) {
            type = metadatum.substring(equals + 1);
            break;
          }
        }
        result.add(type);
      }
    }
    return result.toArray(EMPTY_STR_ARRAY);
  }

  private static boolean isLikeVCardDate(CharSequence value) {
    return value == null || VCARD_LIKE_DATE.matcher(value).matches();
  }

  /**
   * Parses and formats {@code N} fields of the form "Public;John;Q.;Reverend;III" into
   * "Reverend John Q. Public III", splitting on unescaped semicolons before unescaping.
   */
  private static List<List<String>> parseNames(List<Property> properties) {
    List<List<String>> names = null;
    for (Property prop : properties) {
      if (!"N".equalsIgnoreCase(prop.name)) {
        continue;
      }
      String raw = prop.rawValue.trim();
      if (raw.isEmpty()) {
        continue;
      }
      if (prop.quotedPrintable) {
        raw = decodeQuotedPrintable(raw, prop.quotedPrintableCharset);
        if (raw.isEmpty()) {
          continue;
        }
      }
      if (names == null) {
        names = new ArrayList<>(1);
      }
      names.add(toMatchList(formatName(raw, prop.quotedPrintable), null));
    }
    return names;
  }

  private static String formatName(String name, boolean quotedPrintable) {
    String[] components = new String[5];
    int start = 0;
    int componentIndex = 0;
    boolean escaped = false;
    Pattern unescapePattern = quotedPrintable ? QP_SEMICOLON_ESCAPES : VCARD_ESCAPES;
    for (int i = 0; i < name.length() && componentIndex < components.length - 1; i++) {
      char c = name.charAt(i);
      if (escaped) {
        escaped = false;
      } else if (c == '\\') {
        escaped = true;
      } else if (c == ';') {
        components[componentIndex++] = unescape(name.substring(start, i), unescapePattern);
        start = i + 1;
      }
    }
    components[componentIndex] = unescape(name.substring(start), unescapePattern);
    StringBuilder newName = new StringBuilder(100);
    maybeAppendComponent(components, 3, newName);
    maybeAppendComponent(components, 1, newName);
    maybeAppendComponent(components, 2, newName);
    maybeAppendComponent(components, 0, newName);
    maybeAppendComponent(components, 4, newName);
    return newName.toString().trim();
  }

  /**
   * Parses the first non-empty {@code NICKNAME} field, splitting on unescaped commas before
   * unescaping so escaped commas remain inside each nickname.
   */
  private static String[] parseNicknames(List<Property> properties) {
    for (Property prop : properties) {
      if (!"NICKNAME".equalsIgnoreCase(prop.name)) {
        continue;
      }
      String raw = prop.rawValue.trim();
      if (raw.isEmpty()) {
        continue;
      }
      if (prop.quotedPrintable) {
        raw = decodeQuotedPrintable(raw, prop.quotedPrintableCharset);
        if (raw.isEmpty()) {
          continue;
        }
      }
      return splitAndUnescape(raw, ',', prop.quotedPrintable ? QP_COMMA_ESCAPES : VCARD_ESCAPES);
    }
    return null;
  }

  private static String[] splitAndUnescape(String value, char delimiter, Pattern unescapePattern) {
    List<String> parts = new ArrayList<>();
    int start = 0;
    boolean escaped = false;
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      if (escaped) {
        escaped = false;
      } else if (c == '\\') {
        escaped = true;
      } else if (c == delimiter) {
        parts.add(value.substring(start, i));
        start = i + 1;
      }
    }
    parts.add(value.substring(start));
    while (!parts.isEmpty() && parts.get(parts.size() - 1).isEmpty()) {
      parts.remove(parts.size() - 1);
    }
    String[] result = new String[parts.size()];
    for (int i = 0; i < parts.size(); i++) {
      result[i] = unescape(parts.get(i), unescapePattern);
    }
    return result;
  }

  private static void maybeAppendComponent(String[] components, int i, StringBuilder newName) {
    if (components[i] != null && !components[i].isEmpty()) {
      if (newName.length() > 0) {
        newName.append(' ');
      }
      newName.append(components[i]);
    }
  }

}
