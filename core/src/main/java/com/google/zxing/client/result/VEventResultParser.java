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

import java.util.List;

/**
 * Partially implements the iCalendar format's "VEVENT" format for specifying a
 * calendar event. See RFC 2445. This supports SUMMARY, LOCATION, GEO, DTSTART and DTEND fields.
 *
 * @author Sean Owen
 */
public final class VEventResultParser extends ResultParser {

  @Override
  public CalendarParsedResult parse(Result result) {
    String rawText = getMassagedText(result);
    int vEventStart = rawText.indexOf("BEGIN:VEVENT");
    if (vEventStart < 0) {
      return null;
    }
    int vEventEnd = rawText.indexOf("END:VEVENT", vEventStart);
    String vEventText = vEventEnd < 0
        ? rawText.substring(vEventStart)
        : rawText.substring(vEventStart, vEventEnd);
    vEventText = stripValarms(vEventText);

    String summary = matchSingleVCardPrefixedField("SUMMARY", vEventText);
    String start = matchSingleVCardPrefixedField("DTSTART", vEventText);
    if (start == null) {
      return null;
    }
    String end = matchSingleVCardPrefixedField("DTEND", vEventText);
    String duration = matchSingleVCardPrefixedField("DURATION", vEventText);
    String location = matchSingleVCardPrefixedField("LOCATION", vEventText);
    String organizer = stripMailto(matchSingleVCardPrefixedField("ORGANIZER", vEventText));

    String[] attendees = matchVCardPrefixedField("ATTENDEE", vEventText);
    if (attendees != null) {
      for (int i = 0; i < attendees.length; i++) {
        attendees[i] = stripMailto(attendees[i]);
      }
    }
    String description = matchSingleVCardPrefixedField("DESCRIPTION", vEventText);

    String geoString = matchSingleVCardPrefixedField("GEO", vEventText);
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
                                      matchTimeZoneID("DTSTART", vEventText),
                                      end,
                                      matchTimeZoneID("DTEND", vEventText),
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

  private static String matchSingleVCardPrefixedField(CharSequence prefix,
                                                      String rawText) {
    List<String> values = VCardResultParser.matchSingleVCardPrefixedField(prefix, rawText, true, false);
    return values == null || values.isEmpty() ? null : values.get(0);
  }

  private static String matchTimeZoneID(CharSequence prefix, String rawText) {
    List<String> values = VCardResultParser.matchSingleVCardPrefixedField(prefix, rawText, true, false);
    if (values != null && !values.isEmpty()) {
      // The parameters follow the value
      for (String parameter : values.subList(1, values.size())) {
        if (parameter.regionMatches(true, 0, "TZID=", 0, 5)) {
          return parameter.substring(5);
        }
      }
    }
    return null;
  }

  private static String[] matchVCardPrefixedField(CharSequence prefix, String rawText) {
    List<List<String>> values = VCardResultParser.matchVCardPrefixedField(prefix, rawText, true, false);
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

  private static String stripValarms(String text) {
    int alarmStart = text.indexOf("BEGIN:VALARM");
    if (alarmStart < 0) {
      return text;
    }
    StringBuilder sb = new StringBuilder(text.length());
    int pos = 0;
    while (alarmStart >= 0) {
      sb.append(text, pos, alarmStart);
      int alarmEnd = text.indexOf("END:VALARM", alarmStart);
      if (alarmEnd < 0) {
        return sb.toString();
      }
      pos = alarmEnd + "END:VALARM".length();
      alarmStart = text.indexOf("BEGIN:VALARM", pos);
    }
    sb.append(text, pos, text.length());
    return sb.toString();
  }

  private static String stripMailto(String s) {
    if (s != null && (s.startsWith("mailto:") || s.startsWith("MAILTO:"))) {
      s = s.substring(7);
    }
    return s;
  }

}
