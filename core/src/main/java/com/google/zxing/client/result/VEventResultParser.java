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

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Partially implements the iCalendar format's "VEVENT" format for specifying a
 * calendar event. See RFC 2445. This supports SUMMARY, LOCATION, GEO, DTSTART and DTEND fields.
 *
 * @author Sean Owen
 */
public final class VEventResultParser extends ResultParser {

  private static final Pattern BEGIN_VEVENT = Pattern.compile("BEGIN:VEVENT", Pattern.CASE_INSENSITIVE);

  @Override
  public CalendarParsedResult parse(Result result) {
    String rawText = getMassagedText(result);
    if (!BEGIN_VEVENT.matcher(rawText).find()) {
      return null;
    }
    List<VCardResultParser.Property> eventProperties = extractVEventProperties(rawText);
    if (eventProperties == null) {
      return null;
    }

    String summary = matchSingleVCardPrefixedField("SUMMARY", eventProperties);
    List<String> startValues =
        VCardResultParser.matchSingleVCardPrefixedField("DTSTART", eventProperties, true, false);
    String start = firstValue(startValues);
    if (start == null) {
      return null;
    }
    List<String> endValues =
        VCardResultParser.matchSingleVCardPrefixedField("DTEND", eventProperties, true, false);
    String end = firstValue(endValues);
    String duration = matchSingleVCardPrefixedField("DURATION", eventProperties);
    String location = matchSingleVCardPrefixedField("LOCATION", eventProperties);
    String organizer = stripMailto(matchSingleVCardPrefixedField("ORGANIZER", eventProperties));

    String[] attendees = matchVCardPrefixedField("ATTENDEE", eventProperties);
    if (attendees != null) {
      for (int i = 0; i < attendees.length; i++) {
        attendees[i] = stripMailto(attendees[i]);
      }
    }
    String description = matchSingleVCardPrefixedField("DESCRIPTION", eventProperties);

    String geoString = matchSingleVCardPrefixedField("GEO", eventProperties);
    double latitude;
    double longitude;
    if (geoString == null) {
      latitude = Double.NaN;
      longitude = Double.NaN;
    } else {
      int semicolon = geoString.indexOf(';');
      if (semicolon < 0) {
        return null;
      }
      try {
        latitude = Double.parseDouble(geoString.substring(0, semicolon));
        longitude = Double.parseDouble(geoString.substring(semicolon + 1));
      } catch (NumberFormatException ignored) {
        return null;
      }
      if (!(latitude >= -90.0 && latitude <= 90.0 && longitude >= -180.0 && longitude <= 180.0)) {
        return null;
      }
    }

    try {
      return new CalendarParsedResult(summary,
                                      start,
                                      findTimeZoneID(startValues),
                                      end,
                                      findTimeZoneID(endValues),
                                      duration,
                                      location,
                                      organizer,
                                      attendees,
                                      description,
                                      latitude,
                                      longitude);
    } catch (IllegalArgumentException ignored) {
      return null;
    }
  }

  /**
   * Extracts logical properties inside the first {@code BEGIN:VEVENT}..{@code END:VEVENT} block,
   * excluding nested {@code BEGIN:VALARM}..{@code END:VALARM} components. Matching on parsed
   * properties ensures delimiters are line-anchored and case-insensitive.
   */
  private static List<VCardResultParser.Property> extractVEventProperties(String rawText) {
    List<VCardResultParser.Property> allProperties = VCardResultParser.parseProperties(rawText);
    List<VCardResultParser.Property> eventProperties = null;
    int alarmDepth = 0;
    for (VCardResultParser.Property prop : allProperties) {
      if (eventProperties == null) {
        if (isComponentBoundary(prop, "BEGIN", "VEVENT")) {
          eventProperties = new ArrayList<>();
        }
        continue;
      }
      if (isComponentBoundary(prop, "END", "VEVENT")) {
        break;
      }
      if (isComponentBoundary(prop, "BEGIN", "VALARM")) {
        alarmDepth++;
      } else if (isComponentBoundary(prop, "END", "VALARM")) {
        if (alarmDepth > 0) {
          alarmDepth--;
        }
      } else if (alarmDepth == 0) {
        eventProperties.add(prop);
      }
    }
    return eventProperties;
  }

  private static boolean isComponentBoundary(VCardResultParser.Property prop, String keyword, String component) {
    return keyword.equalsIgnoreCase(prop.name) && component.equalsIgnoreCase(prop.rawValue.trim());
  }

  private static String matchSingleVCardPrefixedField(CharSequence prefix,
                                                      List<VCardResultParser.Property> properties) {
    return firstValue(VCardResultParser.matchSingleVCardPrefixedField(prefix, properties, true, false));
  }

  private static String firstValue(List<String> values) {
    return values == null || values.isEmpty() ? null : values.get(0);
  }

  private static String findTimeZoneID(List<String> values) {
    if (values != null) {
      // The parameters follow the value
      for (int i = 1; i < values.size(); i++) {
        String parameter = values.get(i);
        if (parameter.regionMatches(true, 0, "TZID=", 0, 5)) {
          return parameter.substring(5);
        }
      }
    }
    return null;
  }

  private static String[] matchVCardPrefixedField(CharSequence prefix,
                                                  List<VCardResultParser.Property> properties) {
    List<List<String>> values = VCardResultParser.matchVCardPrefixedField(prefix, properties, true, false);
    if (values == null || values.isEmpty()) {
      return null;
    }
    int size = values.size();
    String[] result = new String[size];
    for (int i = 0; i < size; i++) {
      result[i] = values.get(i).get(0);
    }
    return result;
  }

  private static String stripMailto(String s) {
    if (s != null && (s.startsWith("mailto:") || s.startsWith("MAILTO:"))) {
      s = s.substring(7);
    }
    return s;
  }

}
