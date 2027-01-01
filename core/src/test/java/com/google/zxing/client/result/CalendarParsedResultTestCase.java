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

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Result;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Tests {@link CalendarParsedResult}.
 *
 * @author Sean Owen
 */
public final class CalendarParsedResultTestCase extends Assert {

  private static final double EPSILON = 1.0E-10;

  private static DateFormat makeGMTFormat() {
    DateFormat format = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ENGLISH);
    format.setTimeZone(TimeZone.getTimeZone("GMT"));
    return format;
  }

  @Before
  public void setUp() {
    Locale.setDefault(Locale.ENGLISH);
    TimeZone.setDefault(TimeZone.getTimeZone("GMT"));
  }

  @Test
  public void testStartEnd() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "DTEND:20080505T234555Z\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, null, "20080504T123456Z", "20080505T234555Z");
  }

  @Test
  public void testUTCInOtherTimeZones() {
    // Hours around a daylight saving change in each zone, a UTC time that does not exist as a local time
    // in New York (02:30 on the day the clocks go forward), and a date when Moscow was not at today's offset
    String[] utcTimes = {
        "20080309T063000Z", "20081102T053000Z", "20080309T023000Z", "20080330T003000Z", "20120101T120000Z",
        "20080704T120000Z"};
    String[] zones = {"America/New_York", "America/Los_Angeles", "Europe/Moscow", "Europe/Berlin", "Asia/Tokyo"};
    TimeZone defaultTimeZone = TimeZone.getDefault();
    try {
      for (String zone : zones) {
        TimeZone.setDefault(TimeZone.getTimeZone(zone));
        for (String utcTime : utcTimes) {
          doTest("BEGIN:VEVENT\r\nDTSTART:" + utcTime + "\r\nEND:VEVENT", null, null, null, utcTime, null);
        }
      }
    } finally {
      TimeZone.setDefault(defaultTimeZone);
    }
  }

  @Test
  public void testLocalTimeInOtherTimeZone() {
    // A time without Z is still local time: 12:34:56 in New York is 16:34:56 UTC in May
    TimeZone defaultTimeZone = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
      doTest("BEGIN:VEVENT\r\nDTSTART:20080504T123456\r\nEND:VEVENT", null, null, null, "20080504T163456Z", null);
    } finally {
      TimeZone.setDefault(defaultTimeZone);
    }
  }

  @Test
  public void testNominalAndElapsedDurationsAcrossDST() {
    TimeZone previous = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
      doTest("BEGIN:VEVENT\r\nDTSTART:20260307T120000\r\nDURATION:P1D\r\nEND:VEVENT",
          null, null, null, "20260307T170000Z", "20260308T160000Z");
      doTest("BEGIN:VEVENT\r\nDTSTART:20261031T120000\r\nDURATION:P1D\r\nEND:VEVENT",
          null, null, null, "20261031T160000Z", "20261101T170000Z");
      doTest("BEGIN:VEVENT\r\nDTSTART:20260302T120000\r\nDURATION:P1W\r\nEND:VEVENT",
          null, null, null, "20260302T170000Z", "20260309T160000Z");
      doTest("BEGIN:VEVENT\r\nDTSTART:20260307T120000\r\nDURATION:P1DT2H\r\nEND:VEVENT",
          null, null, null, "20260307T170000Z", "20260308T180000Z");
      doTest("BEGIN:VEVENT\r\nDTSTART:20260307T120000\r\nDURATION:PT24H\r\nEND:VEVENT",
          null, null, null, "20260307T170000Z", "20260308T170000Z");
      doTest("BEGIN:VEVENT\r\nDTSTART:20260307T120000Z\r\nDURATION:P1D\r\nEND:VEVENT",
          null, null, null, "20260307T120000Z", "20260308T120000Z");
      doTest("BEGIN:VEVENT\r\nDTSTART:20260101T013000\r\nDURATION:P304D\r\nEND:VEVENT",
          null, null, null, "20260101T063000Z", "20261101T053000Z");
      doTest("BEGIN:VEVENT\r\nDTSTART:20260307T023000\r\nDURATION:P1D\r\nEND:VEVENT",
          null, null, null, "20260307T073000Z", "20260308T073000Z");
    } finally {
      TimeZone.setDefault(previous);
    }
  }

  @Test
  public void testTimeZoneID() {
    TimeZone defaultTimeZone = TimeZone.getDefault();
    try {
      for (String zone : new String[] {"GMT", "America/New_York", "Asia/Tokyo"}) {
        TimeZone.setDefault(TimeZone.getTimeZone(zone));
        // Summer time in Berlin; start and end in different zones
        doTest("BEGIN:VEVENT\r\n" +
               "DTSTART;TZID=Europe/Berlin:20260704T180000\r\n" +
               "DTEND;VALUE=DATE-TIME;tzid=\"Europe/London\":20260704T180000\r\n" +
               "END:VEVENT",
               null, null, null, "20260704T160000Z", "20260704T170000Z");
        // Winter time, with a duration
        doTest("BEGIN:VEVENT\r\n" +
               "DTSTART;TZID=Europe/Berlin:20260104T180000\r\n" +
               "DURATION:PT1H\r\n" +
               "END:VEVENT",
               null, null, null, "20260104T170000Z", "20260104T180000Z");
        // A day later is the same time of day in Berlin, where the clocks went forward in between
        doTest("BEGIN:VEVENT\r\n" +
               "DTSTART;TZID=Europe/Berlin:20260328T120000\r\n" +
               "DURATION:P1D\r\n" +
               "END:VEVENT",
               null, null, null, "20260328T110000Z", "20260329T100000Z");
        // A local time that was skipped in Berlin is rejected, wherever the device is
        assertSame(ParsedResultType.TEXT, ResultParser.parseResult(new Result("BEGIN:VEVENT\r\n" +
            "DTSTART;TZID=Europe/Berlin:20260329T023000\r\n" +
            "END:VEVENT", null, null, BarcodeFormat.QR_CODE)).getType());
        // Year 10000 in UTC
        doTest("BEGIN:VEVENT\r\n" +
               "DTSTART;TZID=America/New_York:99991231T235959\r\n" +
               "END:VEVENT",
               null, null, null, "100000101T045959Z", null);
        // A UTC time and a date have no use for a time zone
        doTest("BEGIN:VEVENT\r\n" +
               "DTSTART;TZID=Europe/Berlin:20260704T180000Z\r\n" +
               "END:VEVENT",
               null, null, null, "20260704T180000Z", null);
        doTest("BEGIN:VEVENT\r\n" +
               "DTSTART;TZID=Europe/Berlin;VALUE=DATE:20260704\r\n" +
               "END:VEVENT",
               null, null, null, "20260704T000000Z", null);
      }
      // A time zone that Java does not know: still local time, here in Tokyo
      doTest("BEGIN:VEVENT\r\n" +
             "DTSTART;TZID=My Time Zone:20260704T180000\r\n" +
             "END:VEVENT",
             null, null, null, "20260704T090000Z", null);
      // Java takes this for Chicago, but it is also used for China: also still local time
      doTest("BEGIN:VEVENT\r\n" +
             "DTSTART;TZID=CST:20260704T180000\r\n" +
             "END:VEVENT",
             null, null, null, "20260704T090000Z", null);
      doTest("BEGIN:VEVENT\r\n" +
             "DTSTART;TZID=UTC:20260704T180000\r\n" +
             "END:VEVENT",
             null, null, null, "20260704T180000Z", null);
    } finally {
      TimeZone.setDefault(defaultTimeZone);
    }
  }

  @Test
  public void testNoVCalendar() {
    doTest(
        "BEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "DTEND:20080505T234555Z\r\n" +
        "END:VEVENT",
        null, null, null, "20080504T123456Z", "20080505T234555Z");
  }

  @Test
  public void testStart() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, null, "20080504T123456Z", null);
  }

  @Test
  public void testDuration() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "DURATION:P1D\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, null, "20080504T123456Z", "20080505T123456Z");
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "DURATION:P1DT2H3M4S\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, null, "20080504T123456Z", "20080505T143800Z");
  }

  @Test
  public void testSummary() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "SUMMARY:foo\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, "foo", null, "20080504T123456Z", null);
  }

  @Test
  public void testLocation() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "LOCATION:Miami\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, "Miami", "20080504T123456Z", null);
  }

  @Test
  public void testDescription() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "DESCRIPTION:This is a test\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        "This is a test", null, null, "20080504T123456Z", null);
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "DESCRIPTION:This is a test\r\n\t with a continuation\r\n" +        
        "END:VEVENT\r\nEND:VCALENDAR",
        "This is a test with a continuation", null, null, "20080504T123456Z", null);
  }

  @Test
  public void testGeo() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "GEO:-12.345;-45.678\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, null, "20080504T123456Z", null, null, null, -12.345, -45.678);
  }

  @Test
  public void testBadGeo() {
    // Not parsed as VEVENT
    Result fakeResult = new Result("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "GEO:-12.345\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR", null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.TEXT, result.getType());
  }

  @Test
  public void testInvalidDate() {
    // Structurally valid (8 digits / T+6 digits) but semantically out of range: month 13 and
    // Feb 31 must be rejected, not silently rolled over into a different, valid-looking date.
    // Such a VEVENT is not a calendar result and falls back to plain text.
    Result badDateTime = new Result("BEGIN:VEVENT\r\n" +
        "DTSTART:20081331T123456Z\r\n" +
        "END:VEVENT", null, null, BarcodeFormat.QR_CODE);
    assertSame(ParsedResultType.TEXT, ResultParser.parseResult(badDateTime).getType());

    Result badAllDay = new Result("BEGIN:VEVENT\r\n" +
        "DTSTART;VALUE=DATE:20080231\r\n" +
        "END:VEVENT", null, null, BarcodeFormat.QR_CODE);
    assertSame(ParsedResultType.TEXT, ResultParser.parseResult(badAllDay).getType());
  }

  @Test
  public void testOrganizer() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "ORGANIZER:mailto:bob@example.org\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, null, "20080504T123456Z", null, "bob@example.org", null, Double.NaN, Double.NaN);
  }

  @Test
  public void testAttendees() {
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "ATTENDEE:mailto:bob@example.org\r\n" +
        "ATTENDEE:mailto:alice@example.org\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        null, null, null, "20080504T123456Z", null, null,
        new String[] {"bob@example.org", "alice@example.org"}, Double.NaN, Double.NaN);
  }

  @Test
  public void testQuotedParameterValues() {
    // Based on examples in RFC 5545, sections 3.2.1, 3.2.4, 3.2.18 and 3.8.1.7
    doTest(
        "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" +
        "DTSTART:20080504T123456Z\r\n" +
        "DESCRIPTION;ALTREP=\"CID:part3.msg.970415T083000@example.com\":Project XYZ Review Meeting\r\n" +
        "LOCATION;ALTREP=\"http://xyzcorp.com/conf-rooms/f123.vcf\":Conference Room - F123\\, Bldg. 002\r\n" +
        "ORGANIZER;SENT-BY=\"mailto:sray@example.com\":mailto:jsmith@example.com\r\n" +
        "ATTENDEE;DELEGATED-FROM=\"mailto:jsmith@example.com\":mailto:jdoe@example.com\r\n" +
        "END:VEVENT\r\nEND:VCALENDAR",
        "Project XYZ Review Meeting", null, "Conference Room - F123, Bldg. 002", "20080504T123456Z", null,
        "jsmith@example.com", new String[] {"jdoe@example.com"}, Double.NaN, Double.NaN);
  }

  @Test
  public void testVEventEscapes() {
    doTest("BEGIN:VEVENT\n" +
           "CREATED:20111109T110351Z\n" +
           "LAST-MODIFIED:20111109T170034Z\n" +
           "DTSTAMP:20111109T170034Z\n" +
           "UID:0f6d14ef-6cb7-4484-9080-61447ccdf9c2\n" +
           "SUMMARY:Summary line\n" +
           "CATEGORIES:Private\n" +
           "DTSTART;TZID=Europe/Vienna:20111110T110000\n" +
           "DTEND;TZID=Europe/Vienna:20111110T120000\n" +
           "LOCATION:Location\\, with\\, escaped\\, commas\n" +
           "DESCRIPTION:Meeting with a friend\\nlook at homepage first\\n\\n\n" +
           "  \\n\n" +
           "SEQUENCE:1\n" +
           "X-MOZ-GENERATION:1\n" +
           "END:VEVENT",
           "Meeting with a friend\nlook at homepage first\n\n \n",
           "Summary line",
           "Location, with, escaped, commas",
           "20111110T100000Z",
           "20111110T110000Z");
  }

  @Test
  public void testAllDayValueDate() {
    doTest("BEGIN:VEVENT\n" +
           "DTSTART;VALUE=DATE:20111110\n" +
           "DTEND;VALUE=DATE:20111110\n" +
           "END:VEVENT",
           null, null, null, "20111110T000000Z", "20111110T000000Z");
  }

  @Test
  public void testVTimezoneAndValarmScopedOut() {
    doTest("BEGIN:VCALENDAR\r\n" +
           "BEGIN:VTIMEZONE\r\n" +
           "TZID:America/New_York\r\n" +
           "BEGIN:DAYLIGHT\r\n" +
           "DTSTART:19700308T020000\r\n" +
           "END:DAYLIGHT\r\n" +
           "END:VTIMEZONE\r\n" +
           "BEGIN:VEVENT\r\n" +
           "BEGIN:VALARM\r\n" +
           "SUMMARY:Alarm Summary\r\n" +
           "DESCRIPTION:Alarm Desc\r\n" +
           "DURATION:PT15M\r\n" +
           "END:VALARM\r\n" +
           "SUMMARY:Real Event\r\n" +
           "DESCRIPTION:Real Desc\r\n" +
           "DTSTART:20200504T120000Z\r\n" +
           "DURATION:P1D\r\n" +
           "END:VEVENT\r\n" +
           "END:VCALENDAR",
           "Real Desc", "Real Event", null, "20200504T120000Z", "20200505T120000Z");
  }

  @Test
  public void testOutOfRangeAndNonFiniteGeoRejected() {
    for (String geo : new String[] {"91.0;0.0", "-91.0;0.0", "0.0;181.0", "0.0;-181.0", "NaN;0.0", "0.0;Infinity"}) {
      Result fakeResult = new Result(
          "BEGIN:VEVENT\r\nDTSTART:20200504T120000Z\r\nGEO:" + geo + "\r\nEND:VEVENT",
          null, null, BarcodeFormat.QR_CODE);
      assertSame("Expected TEXT fallback for GEO:" + geo,
          ParsedResultType.TEXT, ResultParser.parseResult(fakeResult).getType());
    }
  }

  @Test
  public void testAllDayDurationAndInvalidDurations() {
    CalendarParsedResult wholeDay = new CalendarParsedResult(
        null, "20200101", null, "P1D", null, null, null, null, Double.NaN, Double.NaN);
    assertTrue(wholeDay.isStartAllDay());
    assertTrue(wholeDay.isEndAllDay());

    CalendarParsedResult subDay = new CalendarParsedResult(
        null, "20200101", null, "PT12H", null, null, null, null, Double.NaN, Double.NaN);
    assertTrue(subDay.isStartAllDay());
    assertFalse(subDay.isEndAllDay());

    // Empty "P", "PT", trailing "P1DT", and overflowing field values must be treated as invalid (-1 end)
    for (String badDuration : new String[] {"P", "PT", "P1DT", "P9999999999D"}) {
      CalendarParsedResult res = new CalendarParsedResult(
          null, "20200101T120000Z", null, badDuration, null, null, null, null, Double.NaN, Double.NaN);
      assertEquals("Expected no end timestamp for invalid duration " + badDuration, -1L, res.getEndTimestamp());
    }
  }

  @Test
  public void testEmptyCRLFFieldsAndMissingEnd() {
    // Empty CRLF DTEND / GEO must be ignored instead of breaking the VEVENT
    doTest("BEGIN:VEVENT\r\n" +
           "SUMMARY:Meeting\r\n" +
           "DTSTART:20200504T120000Z\r\n" +
           "DTEND:\r\n" +
           "GEO:\r\n" +
           "END:VEVENT",
           null, "Meeting", null, "20200504T120000Z", null);

    // Omitting END:VEVENT and trailing newline must not drop the final property
    doTest("BEGIN:VEVENT\r\n" +
           "DTSTART:20200504T120000Z\r\n" +
           "SUMMARY:Final Property",
           null, "Final Property", null, "20200504T120000Z", null);
  }

  @Test
  public void testDelimitersLineAnchoredAndCaseInsensitive() {
    // END:VEVENT and BEGIN:VALARM inside property values must not truncate the event;
    // lowercase begin:valarm/end:valarm must still be stripped.
    doTest("BEGIN:VCALENDAR\r\n" +
           "begin:vevent\r\n" +
           "SUMMARY:Review END:VEVENT and BEGIN:VALARM\r\n" +
           "begin:valarm\r\n" +
           "SUMMARY:Alarm Summary\r\n" +
           "DESCRIPTION:Mentions END:VALARM\r\n" +
           "LOCATION:Alarm Location\r\n" +
           "end:valarm\r\n" +
           "DTSTART:20200504T120000Z\r\n" +
           "LOCATION:Real Room\r\n" +
           "end:vevent\r\n" +
           "END:VCALENDAR",
           null, "Review END:VEVENT and BEGIN:VALARM", "Real Room", "20200504T120000Z", null);
  }

  @Test
  @SuppressWarnings("deprecation")
  public void testPre1970Timestamps() {
    DateFormat gmt = makeGMTFormat();

    CalendarParsedResult withEnd = (CalendarParsedResult) ResultParser.parseResult(new Result(
        "BEGIN:VEVENT\r\nSUMMARY:Apollo 11\r\n" +
        "DTSTART:19690720T201740Z\r\n" +
        "DTEND:19690721T175400Z\r\nEND:VEVENT",
        null, null, BarcodeFormat.QR_CODE));
    assertTrue(withEnd.getStartTimestamp() < 0L);
    assertTrue(withEnd.getEndTimestamp() < 0L);
    assertNotNull(withEnd.getEnd());
    assertEquals("19690720T201740Z", gmt.format(withEnd.getStartTimestamp()));
    assertEquals("19690721T175400Z", gmt.format(withEnd.getEnd()));
    String[] lines = withEnd.getDisplayResult().split("\n");
    assertEquals(3, lines.length);
    assertEquals("Apollo 11", lines[0]);
    assertTrue("Expected formatted start date: " + lines[1], lines[1].contains("1969"));
    assertTrue("Expected formatted end date: " + lines[2], lines[2].contains("1969"));

    CalendarParsedResult withDuration = (CalendarParsedResult) ResultParser.parseResult(new Result(
        "BEGIN:VEVENT\r\nSUMMARY:Apollo 11\r\nDTSTART:19690720T201740Z\r\nDURATION:PT1H\r\nEND:VEVENT",
        null, null, BarcodeFormat.QR_CODE));
    assertNotNull(withDuration.getEnd());
    assertEquals("19690720T211740Z", gmt.format(withDuration.getEnd()));

    CalendarParsedResult withoutEnd = (CalendarParsedResult) ResultParser.parseResult(new Result(
        "BEGIN:VEVENT\r\nSUMMARY:Apollo 11\r\nDTSTART:19690720T201740Z\r\nEND:VEVENT",
        null, null, BarcodeFormat.QR_CODE));
    assertTrue(withoutEnd.getStartTimestamp() < 0L);
    assertNull(withoutEnd.getEnd());
    assertEquals(-1L, withoutEnd.getEndTimestamp());
    String[] startOnlyLines = withoutEnd.getDisplayResult().split("\n");
    assertEquals(2, startOnlyLines.length);
    assertTrue("Expected formatted start date: " + startOnlyLines[1], startOnlyLines[1].contains("1969"));
  }

  @Test
  public void testVEventFoldedHeaderParameters() {
    doTest(
        "BEGIN:VEVENT\r\n" +
        "SUMMARY:Meeting\r\n" +
        "DTSTART;TZID=America/\r\n" +
        " New_York:20240501T120000\r\n" +
        "END:VEVENT",
        null, "Meeting", null, "20240501T160000Z", null);
  }

  private static void doTest(String contents,
                             String description,
                             String summary,
                             String location,
                             String startString,
                             String endString) {
    doTest(contents, description, summary, location, startString, endString, null, null, Double.NaN, Double.NaN);
  }

  private static void doTest(String contents,
                             String description,
                             String summary,
                             String location,
                             String startString,
                             String endString,
                             String organizer,
                             String[] attendees,
                             double latitude,
                             double longitude) {
    Result fakeResult = new Result(contents, null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.CALENDAR, result.getType());
    CalendarParsedResult calResult = (CalendarParsedResult) result;
    assertEquals(description, calResult.getDescription());
    assertEquals(summary, calResult.getSummary());
    assertEquals(location, calResult.getLocation());
    DateFormat dateFormat = makeGMTFormat();
    assertEquals(startString, dateFormat.format(calResult.getStartTimestamp()));
    assertEquals(endString, calResult.getEndTimestamp() < 0L ? null : dateFormat.format(calResult.getEndTimestamp()));
    assertEquals(organizer, calResult.getOrganizer());
    assertArrayEquals(attendees, calResult.getAttendees());
    assertEqualOrNaN(latitude, calResult.getLatitude());
    assertEqualOrNaN(longitude, calResult.getLongitude());
  }

  private static void assertEqualOrNaN(double expected, double actual) {
    if (Double.isNaN(expected)) {
      assertTrue(Double.isNaN(actual));
    } else {
      assertEquals(expected, actual, EPSILON);
    }
  }

}