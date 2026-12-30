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

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Represents a parsed result that encodes a calendar event at a certain time, optionally
 * with attendees and a location.
 *
 * @author Sean Owen
 */
public final class CalendarParsedResult extends ParsedResult {

  private static final Pattern RFC2445_DURATION =
      Pattern.compile("P(?:(\\d+)W)?(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?");
  private static final long[] RFC2445_DURATION_FIELD_UNITS = {
      7 * 24 * 60 * 60 * 1000L, // 1 week
      24 * 60 * 60 * 1000L, // 1 day
      60 * 60 * 1000L, // 1 hour
      60 * 1000L, // 1 minute
      1000L, // 1 second
  };

  private static final Pattern DATE_TIME = Pattern.compile("[0-9]{8}(T[0-9]{6}Z?)?");

  private final String summary;
  private final long start;
  private final boolean startAllDay;
  private final long end;
  private final boolean endAllDay;
  private final String location;
  private final String organizer;
  private final String[] attendees;
  private final String description;
  private final double latitude;
  private final double longitude;

  public CalendarParsedResult(String summary,
                              String startString,
                              String endString,
                              String durationString,
                              String location,
                              String organizer,
                              String[] attendees,
                              String description,
                              double latitude,
                              double longitude) {
    this(summary, startString, null, endString, null, durationString, location, organizer, attendees, description,
        latitude, longitude);
  }

  /**
   * @param startTimeZoneID ID of the time zone that the start is given in, like "Europe/Vienna", or {@code null}
   * @param endTimeZoneID the same for the end
   */
  CalendarParsedResult(String summary,
                       String startString,
                       String startTimeZoneID,
                       String endString,
                       String endTimeZoneID,
                       String durationString,
                       String location,
                       String organizer,
                       String[] attendees,
                       String description,
                       double latitude,
                       double longitude) {
    super(ParsedResultType.CALENDAR);
    this.summary = summary;

    TimeZone startZone = startString.endsWith("Z") ? null : TimeZone.getDefault();
    String startUTC = localTimeToUTC(startString, startTimeZoneID);
    if (!startUTC.equals(startString)) {
      startZone = TimeZone.getTimeZone(startTimeZoneID);
    }

    try {
      this.start = parseDate(startUTC);
    } catch (ParseException pe) {
      throw new IllegalArgumentException(pe.toString());
    }

    this.startAllDay = startString.length() == 8;
    if (endString == null) {
      long durationMS = parseDurationMS(durationString, start, startAllDay ? null : startZone);
      end = durationMS < 0L ? -1L : start + durationMS;
      this.endAllDay = startAllDay && durationMS >= 0L && durationMS % RFC2445_DURATION_FIELD_UNITS[1] == 0L;
    } else {
      try {
        this.end = parseDate(localTimeToUTC(endString, endTimeZoneID));
      } catch (ParseException pe) {
        throw new IllegalArgumentException(pe.toString());
      }
      this.endAllDay = endString.length() == 8;
    }

    this.location = location;
    this.organizer = organizer;
    this.attendees = attendees;
    this.description = description;
    this.latitude = latitude;
    this.longitude = longitude;
  }

  public String getSummary() {
    return summary;
  }

  /**
   * @return start time
   * @deprecated use {@link #getStartTimestamp()}
   */
  @Deprecated
  public Date getStart() {
    return new Date(start);
  }

  /**
   * @return start time
   * @see #getEndTimestamp()
   */
  public long getStartTimestamp() {
    return start;
  }

  /**
   * @return true if start time was specified as a whole day
   */
  public boolean isStartAllDay() {
    return startAllDay;
  }

  /**
   * @return event end {@link Date}, or {@code null} if event has no duration
   * @deprecated use {@link #getEndTimestamp()}
   */
  @Deprecated
  public Date getEnd() {
    return end < 0L ? null : new Date(end);
  }

  /**
   * @return event end {@link Date}, or -1 if event has no duration
   * @see #getStartTimestamp()
   */
  public long getEndTimestamp() {
    return end;
  }

  /**
   * @return true if end time was specified as a whole day
   */
  public boolean isEndAllDay() {
    return endAllDay;
  }

  public String getLocation() {
    return location;
  }

  public String getOrganizer() {
    return organizer;
  }

  public String[] getAttendees() {
    return attendees;
  }

  public String getDescription() {
    return description;
  }

  public double getLatitude() {
    return latitude;
  }

  public double getLongitude() {
    return longitude;
  }

  @Override
  public String getDisplayResult() {
    StringBuilder result = new StringBuilder(100);
    maybeAppend(summary, result);
    maybeAppend(format(startAllDay, start), result);
    maybeAppend(format(endAllDay, end), result);
    maybeAppend(location, result);
    maybeAppend(organizer, result);
    maybeAppend(attendees, result);
    maybeAppend(description, result);
    return result.toString();
  }

  /**
   * Parses a string as a date. RFC 2445 allows the start and end fields to be of type DATE (e.g. 20081021)
   * or DATE-TIME (e.g. 20081021T123000 for local time, or 20081021T123000Z for UTC).
   *
   * @param when The string to parse
   * @throws ParseException if not able to parse as a date
   */
  private static long parseDate(String when) throws ParseException {
    if (!DATE_TIME.matcher(when).matches()) {
      throw new ParseException(when, 0);
    }
    if (when.length() == 8) {
      // Show only year/month/day
      // For dates without a time, for purposes of interacting with Android, the resulting timestamp
      // needs to be midnight of that day in GMT. See:
      // http://code.google.com/p/android/issues/detail?id=8330
      return parseDateTimeString(when, "yyyyMMdd", TimeZone.getTimeZone("GMT"));
    }
    // The when string can be local time, or UTC if it ends with a Z
    if (when.length() == 16 && when.charAt(15) == 'Z') {
      return parseDateTimeString(when.substring(0, 15), "yyyyMMdd'T'HHmmss", TimeZone.getTimeZone("GMT"));
    }
    return parseDateTimeString(when, "yyyyMMdd'T'HHmmss", TimeZone.getDefault());
  }

  /**
   * Converts a local time in a given time zone to UTC, in the same RFC 2445 format.
   *
   * @param when the date or date-time to convert
   * @param timeZoneID ID of the time zone, like "Europe/Vienna", or {@code null}
   * @return the time in UTC; or the input, if it can't be converted or the time zone is not known or ambiguous
   */
  private static String localTimeToUTC(String when, String timeZoneID) {
    if (timeZoneID == null || when.length() != 15 || !DATE_TIME.matcher(when).matches()) {
      return when; // A date only, already UTC, or invalid
    }
    boolean isUTC = "UTC".equals(timeZoneID) || "GMT".equals(timeZoneID);
    if (!isUTC && timeZoneID.length() <= 3) {
      return when; // An abbreviation like "CST", which means different zones in different countries
    }
    TimeZone timeZone = TimeZone.getTimeZone(timeZoneID);
    if (!isUTC && "GMT".equals(timeZone.getID())) {
      return when; // GMT is what getTimeZone() returns for an ID that it does not know
    }
    try {
      long time = parseDateTimeString(when, "yyyyMMdd'T'HHmmss", timeZone);
      DateFormat format = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ENGLISH);
      format.setTimeZone(TimeZone.getTimeZone("GMT"));
      String utc = format.format(time);
      return DATE_TIME.matcher(utc).matches() ? utc : when; // The end of year 9999 may become year 10000
    } catch (ParseException ignored) {
      return when;
    }
  }

  private static String format(boolean allDay, long date) {
    if (date < 0L) {
      return null;
    }
    DateFormat format;
    if (allDay) {
      format = DateFormat.getDateInstance(DateFormat.MEDIUM);
      // A date without a time is midnight of that day in GMT; see parseDate()
      format.setTimeZone(TimeZone.getTimeZone("GMT"));
    } else {
      format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM);
    }
    return format.format(date);
  }

  private static long parseDurationMS(CharSequence durationString, long start, TimeZone localZone) {
    if (durationString == null) {
      return -1L;
    }
    Matcher m = RFC2445_DURATION.matcher(durationString);
    if (!m.matches() || durationString.charAt(durationString.length() - 1) == 'T') {
      return -1L;
    }
    long durationMS = 0L;
    long nominalDaysMS = 0L;
    boolean hasField = false;
    for (int i = 0; i < RFC2445_DURATION_FIELD_UNITS.length; i++) {
      String fieldValue = m.group(i + 1);
      if (fieldValue != null) {
        hasField = true;
        try {
          long amount = RFC2445_DURATION_FIELD_UNITS[i] * Integer.parseInt(fieldValue);
          durationMS += amount;
          if (i < 2) {
            nominalDaysMS += amount;
          }
        } catch (NumberFormatException ignored) {
          return -1L;
        }
      }
    }
    if (localZone != null && nominalDaysMS > 0L) {
      // RFC 5545 section 3.3.6: add weeks/days on the local calendar before elapsed hours/minutes.
      int startOffset = localZone.getOffset(start);
      long targetWallTime = start + startOffset + nominalDaysMS;
      durationMS += startOffset - offsetForLocalTime(targetWallTime, localZone);
    }
    return hasField ? durationMS : -1L;
  }

  private static int offsetForLocalTime(long wallTime, TimeZone zone) {
    // At an overlap pick the first occurrence; in a gap use the offset preceding the change
    // (RFC 5545 section 3.3.5). Else use the offset that maps back to this wall time.
    int earlierOffset = zone.getOffset(wallTime - RFC2445_DURATION_FIELD_UNITS[1]);
    int offset = zone.getOffset(wallTime - earlierOffset);
    return zone.getOffset(wallTime - offset) == offset ? offset : earlierOffset;
  }

  private static long parseDateTimeString(String dateTimeString, String pattern, TimeZone timeZone)
      throws ParseException {
    DateFormat format = new SimpleDateFormat(pattern, Locale.ENGLISH);
    format.setTimeZone(timeZone);
    // Reject out-of-range fields (for example month 13, day 32 or hour 24) instead of silently
    // rolling them over into a different, valid-looking date-time.
    format.setLenient(false);
    return format.parse(dateTimeString).getTime();
  }

}
