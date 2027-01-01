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
import org.junit.Test;

/**
 * Tests {@link AddressBookParsedResult}.
 *
 * @author Sean Owen
 */
public final class AddressBookParsedResultTestCase extends Assert {

  @Test
  public void testAddressBookDocomo() {
    doTest("MECARD:N:Sean Owen;;", null, new String[] {"Sean Owen"},
        null, null, null, null, null, null, null, null, null);
    doTest("MECARD:NOTE:ZXing Team;N:Sean Owen;URL:google.com;EMAIL:srowen@example.org;;",
        null, new String[] {"Sean Owen"}, null, null, new String[] {"srowen@example.org"}, null, null, null,
        new String[] {"google.com"}, null, "ZXing Team");
  }

  @Test
  public void testAddressBookDocomoFieldPrefixInsideValue() {
    doTest("MECARD:NOTE:Door PIN:1234;N:Sean Owen;;", null, new String[] {"Sean Owen"},
        null, null, null, null, null, null, null, null, "Door PIN:1234");
    doTest("MECARD:N:Sean Owen;NOTE:Desk\\;TEL:555;TEL:+12125551212;;", null, new String[] {"Sean Owen"},
        null, null, null, new String[] {"+12125551212"}, null, null, null, null, "Desk;TEL:555");
  }

  @Test
  public void testContactURLsWithUserInHostAreDropped() {
    doTest("MECARD:N:Sean Owen;URL:http://yourbank.com@phisher.example;URL:https://example.com;;",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           new String[] {"https://example.com"}, null, null);
    doTest("MECARD:N:Sean Owen;URL:yourbank.com@phisher.example;;",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           null, null, null);
    doTest("BEGIN:VCARD\r\nN:Owen;Sean\r\nURL:http://yourbank.com@phisher.example\r\n" +
           "URL:https://example.com\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           new String[] {"https://example.com"}, null, null);
    doTest("BEGIN:VCARD\r\nN:Owen;Sean\r\nURL:yourbank.com@phisher.example\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           null, null, null);
    // Scheme-less and protocol-relative forms with :// in path/query, extra slashes, or leading whitespace
    doTest("MECARD:N:Sean Owen;URL:yourbank.com@phisher.example/?next=https://example.com;;",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           null, null, null);
    doTest("MECARD:N:Sean Owen;URL://yourbank.com@phisher.example/?next=https://example.com;;",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           null, null, null);
    doTest("MECARD:N:Sean Owen;URL:///yourbank.com@phisher.example;;",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           null, null, null);
    doTest("BEGIN:VCARD\r\nN:Owen;Sean\r\n" +
           "URL;ENCODING=QUOTED-PRINTABLE:=20//yourbank.com@phisher.example\r\n" +
           "URL:http:/\\n/yourbank.com@phisher.example\r\n" +
           "URL:http:\\\\/yourbank.com@phisher.example\r\n" +
           "URL:http:yourbank.com@phisher.example\r\n" +
           "URL:yourbank.com:pass@phisher.example\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           null, null, null);
    // Legitimate URLs with '@' outside the authority must be preserved
    doTest("BEGIN:VCARD\r\nN:Owen;Sean\r\n" +
           "URL:https://example.com/@user\r\n" +
           "URL:example.com/@user\r\n" +
           "URL:https://example.com?email=alice@example.com\r\n" +
           "URL:https://example.com#alice@example.com\r\n" +
           "URL:https://example.com/events?time=12:00&email=alice@example.com\r\n" +
           "URL:example.com/path?x=foo://@\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null,
           new String[] {
               "https://example.com/@user",
               "example.com/@user",
               "https://example.com?email=alice@example.com",
               "https://example.com#alice@example.com",
               "https://example.com/events?time=12:00&email=alice@example.com",
               "example.com/path?x=foo://@"
           }, null, null);
  }

  @Test
  public void testAddressBookAU() {
    doTest("MEMORY:foo\r\nNAME1:Sean\r\nTEL1:+12125551212\r\n",
        null, new String[] {"Sean"}, null, null, null, new String[] {"+12125551212"}, null, null, null, null, "foo");
    // A bare LF inside a field value must not start a new AU address book field
    doTest("MEMORY:line1\nMAIL1:evil@example.com\r\nNAME1:Sean\r\n",
        null, new String[] {"Sean"}, null, null, null, null, null, null, null, null,
        "line1\nMAIL1:evil@example.com");
  }

  @Test
  public void testVCard() {
    doTest("BEGIN:VCARD\r\nADR;HOME:123 Main St\r\nVERSION:2.1\r\nN:Owen;Sean\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, new String[] {"123 Main St"},
           null, null, null, null, null, null, null);
  }

  @Test
  public void testVCardFullN() {
    doTest("BEGIN:VCARD\r\nVERSION:2.1\r\nN:Owen;Sean;T;Mr.;Esq.\r\nEND:VCARD",
           null, new String[] {"Mr. Sean T Owen Esq."}, null, null, null, null, null, null, null, null, null);
  }

  @Test
  public void testVCardFullN2() {
    doTest("BEGIN:VCARD\r\nVERSION:2.1\r\nN:Owen;Sean;;;\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null, null, null, null);
  }

  @Test
  public void testVCardFullN3() {
    doTest("BEGIN:VCARD\r\nVERSION:2.1\r\nN:;Sean;;;\r\nEND:VCARD",
           null, new String[] {"Sean"}, null, null, null, null, null, null, null, null, null);
  }

  @Test
  public void testVCardCaseInsensitive() {
    doTest("begin:vcard\r\nadr;HOME:123 Main St\r\nVersion:2.1\r\nn:Owen;Sean\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, new String[] {"123 Main St"},
           null, null, null, null, null, null, null);
  }

  @Test
  public void testEscapedVCard() {
    doTest("BEGIN:VCARD\r\nADR;HOME:123\\;\\\\ Main\\, St\\nHome\r\nVERSION:2.1\r\nN:Owen;Sean\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, new String[] {"123;\\ Main, St\nHome"},
           null, null, null, null, null, null, null);
  }

  @Test
  public void testBizcard() {
    doTest("BIZCARD:N:Sean;X:Owen;C:Google;A:123 Main St;M:+12125551212;E:srowen@example.org;",
        null, new String[] {"Sean Owen"}, null, new String[] {"123 Main St"}, new String[] {"srowen@example.org"},
        new String[] {"+12125551212"}, null, "Google", null, null, null);
  }

  @Test
  public void testSeveralAddresses() {
    doTest("MECARD:N:Foo Bar;ORG:Company;TEL:5555555555;EMAIL:foo.bar@xyz.com;ADR:City, 10001;" +
           "ADR:City, 10001;NOTE:This is the memo.;;",
           null, new String[] {"Foo Bar"}, null, new String[] {"City, 10001", "City, 10001"},
           new String[] {"foo.bar@xyz.com"},
           new String[] {"5555555555" }, null, "Company", null, null, "This is the memo.");
  }

  @Test
  public void testQuotedPrintable() {
    doTest("BEGIN:VCARD\r\nADR;HOME;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:;;" +
           "=38=38=20=4C=79=6E=62=72=6F=6F=6B=0D=0A=43=\r\n" +
           "=4F=20=36=39=39=\r\n" +
           "=39=39;;;\r\nEND:VCARD",
           null, null, null, new String[] {"88 Lynbrook\r\nCO 69999"},
           null, null, null, null, null, null, null);
  }

  @Test
  public void testVCardEscape() {
    doTest("BEGIN:VCARD\r\nNOTE:foo\\nbar\r\nEND:VCARD",
           null, null, null, null, null, null, null, null, null, null, "foo\nbar");
    doTest("BEGIN:VCARD\r\nNOTE:foo\\;bar\r\nEND:VCARD",
               null, null, null, null, null, null, null, null, null, null, "foo;bar");
    doTest("BEGIN:VCARD\r\nNOTE:foo\\\\bar\r\nEND:VCARD",
                   null, null, null, null, null, null, null, null, null, null, "foo\\bar");
    doTest("BEGIN:VCARD\r\nNOTE:foo\\,bar\r\nEND:VCARD",
                       null, null, null, null, null, null, null, null, null, null, "foo,bar");
    doTest("BEGIN:VCARD\r\nNOTE:foo\\\\nbar\r\nEND:VCARD",
           null, null, null, null, null, null, null, null, null, null, "foo\\nbar");
    doTest("BEGIN:VCARD\r\nADR:;;foo\\\\;bar;;;\r\nORG:Org\\\\;Dept\r\nEND:VCARD",
           null, null, null, new String[] {"foo\\\nbar"}, null, null, null, "Org\\\nDept", null, null, null);
  }

  @Test
  public void testVCardValueURI() {
    doTest("BEGIN:VCARD\r\nTEL;VALUE=uri:tel:+1-555-555-1212\r\nEND:VCARD",
        null, null, null, null, null, new String[] { "+1-555-555-1212" }, new String[] { null },
        null, null, null, null);
    doTest("BEGIN:VCARD\r\nTEL;VALUE=URI:tel:+1-555-555-1212\r\nEMAIL;VALUE=URI:mailto:a@example.com\r\n" +
           "URL;VALUE=uri:https://example.com\r\nURL;VALUE=URI:http://example.org/p\r\nEND:VCARD",
        null, null, null, null, new String[] { "a@example.com" },
        new String[] { "+1-555-555-1212" }, new String[] { null },
        null, new String[] { "https://example.com", "http://example.org/p" }, null, null);

    doTest("BEGIN:VCARD\r\nN;VALUE=text:Owen;Sean\r\nEND:VCARD",
        null, new String[] {"Sean Owen"}, null, null, null, null, null, null, null, null, null);
  }

  @Test
  public void testVCardQuotedPrintableEscapesAndContinuations() {
    // QP ADR/ORG: escaped backslash before semicolon and escaped semicolon
    doTest("BEGIN:VCARD\r\nADR;ENCODING=QUOTED-PRINTABLE:;;foo\\\\;bar;;;\r\n" +
           "ORG;ENCODING=QUOTED-PRINTABLE:123\\;Main;Dept\r\nEND:VCARD",
           null, null, null, new String[] {"foo\\\nbar"}, null, null, null, "123;Main\nDept", null, null, null);

    // =x\n, =\n\n, and metadata ending in '=' before ':' must not swallow following fields
    doTest("BEGIN:VCARD\nNOTE;ENCODING=QUOTED-PRINTABLE:a=b\nTEL:555\nEND:VCARD",
           null, null, null, null, null, new String[] {"555"}, new String[] {null}, null, null, null, "ab");
    doTest("BEGIN:VCARD\nNOTE;ENCODING=QUOTED-PRINTABLE:foo=\n\nTEL:555\nEND:VCARD",
           null, null, null, null, null, new String[] {"555"}, new String[] {null}, null, null, null, "foo");
    doTest("BEGIN:VCARD\nNOTE;ENCODING=QUOTED-PRINTABLE;X=:\nTEL:555\nEND:VCARD",
           null, null, null, null, null, new String[] {"555"}, new String[] {null}, null, null, null, null);

    // Malformed header without colon must not bleed across newline into next property
    doTest("BEGIN:VCARD\r\nTEL;HOME\r\nEMAIL:foo@bar.com\r\nEND:VCARD",
           null, null, null, null, new String[] {"foo@bar.com"}, null, null, null, null, null, null);
  }

  @Test
  public void testMemoryWordDoesNotHijackVCardOrText() {
    doTest("BEGIN:VCARD\r\nFN:Alice\r\nORG:KINGSTON MEMORY\r\nEND:VCARD",
           null, new String[] {"Alice"}, null, null, null, null, null, "KINGSTON MEMORY", null, null, null);
    ParsedResult text = ResultParser.parseResult(
        new Result("IN MEMORY OF\r\nSOMEONE", null, null, BarcodeFormat.QR_CODE));
    assertSame(ParsedResultType.TEXT, text.getType());
  }

  @Test
  public void testVCardTypes() {
    doTest("BEGIN:VCARD\r\nTEL;HOME:\r\nTEL;WORK:10\r\nTEL:20\r\nTEL;CELL:30\r\nEND:VCARD",
           null, null, null, null, null, new String[] { "10", "20", "30" },
           new String[] { "WORK", null, "CELL" }, null, null, null, null);
  }

  @Test
  public void testVCardGroupedProperties() {
    AddressBookParsedResult result = parseVCard(
        "item1.TEL;TYPE=CELL:5551234\r\nitem1.X-ABLabel:Mobile\r\n" +
        "item2.EMAIL:owen@example.org\r\nitem2.X-ABLabel:Personal\r\n" +
        "item3.URL:https://example.org\r\nitem3.X-ABLabel:Website\r\n" +
        "item4.ADR:;;123 Main Street;Any Town;;;\r\nitem4.X-ABLabel:Office");
    assertArrayEquals(new String[] {"5551234"}, result.getPhoneNumbers());
    assertArrayEquals(new String[] {"CELL"}, result.getPhoneTypes());
    assertArrayEquals(new String[] {"owen@example.org"}, result.getEmails());
    assertArrayEquals(new String[] {null}, result.getEmailTypes());
    assertArrayEquals(new String[] {"https://example.org"}, result.getURLs());
    assertArrayEquals(new String[] {"123 Main Street\nAny Town"}, result.getAddresses());
    assertArrayEquals(new String[] {null}, result.getAddressTypes());
  }

  @Test
  public void testVCardMixedGroupedAndUngroupedPhones() {
    AddressBookParsedResult result = parseVCard("TEL:111\r\nWORK-1.TEL;TYPE=WORK:222\r\nTEL:333");
    assertArrayEquals(new String[] {"111", "222", "333"}, result.getPhoneNumbers());
    assertArrayEquals(new String[] {null, "WORK", null}, result.getPhoneTypes());
  }

  @Test
  public void testVCardIgnoresPhoneInNoteAndExtension() {
    AddressBookParsedResult result = parseVCard("NOTE:See x.TEL:1 here\r\nX-TEL:1");
    assertEquals("See x.TEL:1 here", result.getNote());
    assertNull(result.getPhoneNumbers());
  }

  @Test
  public void testVCardQuotedParameterValues() {
    // Based on examples in RFC 6350, sections 6.3.1 and 6.4.1
    doTest("BEGIN:VCARD\r\nFN:Owen\r\n" +
           "ADR;GEO=\"geo:12.3457,78.910\";LABEL=\"Mr. John Q. Public, Esq.\\nMail Drop: TNE QB\\n" +
           "123 Main Street\\nAny Town, CA  91921-1234\\nU.S.A.\":;;123 Main Street;Any Town;CA;91921-1234;U.S.A.\r\n" +
           "END:VCARD",
           null, new String[] {"Owen"}, null, new String[] {"123 Main Street\nAny Town\nCA\n91921-1234\nU.S.A."},
           null, null, null, null, null, null, null);
    AddressBookParsedResult result = parseVCard("TEL;VALUE=uri;PREF=1;TYPE=\"voice,home\":tel:+1-555-555-5555");
    assertArrayEquals(new String[] {"+1-555-555-5555"}, result.getPhoneNumbers());
    assertArrayEquals(new String[] {"voice,home"}, result.getPhoneTypes());

    // A semicolon in a quoted value doesn't separate parameters
    result = parseVCard("TEL;X-NOTE=\"a;b: c\";TYPE=CELL:12125551212");
    assertArrayEquals(new String[] {"12125551212"}, result.getPhoneNumbers());
    assertArrayEquals(new String[] {"CELL"}, result.getPhoneTypes());

    // A quote that does not enclose a whole value is an ordinary character
    result = parseVCard("TEL;X-NOTE=\"a;TYPE=CELL:12125551212");
    assertArrayEquals(new String[] {"12125551212"}, result.getPhoneNumbers());
    assertArrayEquals(new String[] {"CELL"}, result.getPhoneTypes());
    result = parseVCard("NOTE;X-SIZE=5\":She said \"hi\": bye");
    assertEquals("She said \"hi\": bye", result.getNote());
  }

  @Test
  public void testVCardQuotedParameterValueList() {
    checkPhone("TEL;TYPE=\"voice\",\"home\":12125551212", "12125551212", "voice,home");
    checkPhone("TEL;X-NOTE=\"a:b\",c,\"d;e:f\";TYPE=CELL:12125551212", "12125551212", "CELL");
  }

  @Test
  public void testVCardQuotedKnownParameters() {
    checkPhone("TEL;VALUE=\"uri\";TYPE=\"CELL\":tel:+1-555-555-5555", "+1-555-555-5555", "CELL");
    AddressBookParsedResult result =
        parseVCard("NOTE;ENCODING=\"QUOTED-PRINTABLE\";CHARSET=\"UTF-8\":caf=C3=A9");
    assertEquals("caf\u00e9", result.getNote());
  }

  @Test
  public void testVCardUnpairedQuotesInParameters() {
    // A closing quote must end the parameter value, so this one doesn't reach into the field value
    assertEquals("She said \"hi:bye\"", parseVCard("NOTE;X-NOTE=\"a:She said \"hi:bye\"").getNote());

    // An unclosed quote doesn't pair up with the opening quote of a later parameter
    checkPhone("TEL;X-NOTE=\"a;TYPE=\"CELL\":12125551212", "12125551212", "CELL");
    checkPhone("TEL;X-NOTE=\"a;VALUE=\"uri\":tel:+1-555-555-5555", "+1-555-555-5555", null);
    assertEquals("caf\u00e9",
                 parseVCard("NOTE;X-NOTE=\"a;ENCODING=\"QUOTED-PRINTABLE\":caf=C3=A9").getNote());

    // Quotes around only part of a value are kept
    checkPhone("TEL;TYPE=\"home\"work:12125551212", "12125551212", "\"home\"work");

    // A stray quote doesn't affect a quoted value elsewhere on the line
    checkPhone("TEL;X-A=\"foo:bar\";X-SIZE=5\":12125551212", "12125551212", null);
    checkPhone("TEL;X-SIZE=5\";X-A=\"foo:bar\";TYPE=CELL:12125551212", "12125551212", "CELL");
  }

  @Test
  public void testVCardEmptyParameters() {
    checkPhone("TEL;:123", "123", null);
    checkPhone("TEL;;:123", "123", null);
    checkPhone("TEL;TYPE=CELL;:123", "123", "CELL");
  }

  @Test
  public void testVCardManyQuotesInParameters() {
    StringBuilder parameters = new StringBuilder();
    for (int i = 0; i < 20000; i++) {
      parameters.append(";A=\"b:c\",\";D=\"");
    }
    checkPhone("TEL" + parameters + ";TYPE=CELL:12125551212", "12125551212", "CELL");
  }

  @Test
  public void testVCardEmptyCRLFAndMissingTrailingNewline() {
    // Empty CRLF FN must be skipped so fallback to N still occurs
    doTest("BEGIN:VCARD\r\nFN:\r\nN:Owen;Sean\r\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null, null, null, null);
    // Omitting END:VCARD and trailing newline must not drop the final property
    doTest("BEGIN:VCARD\r\nFN:Sean Owen\r\nTEL:5551234",
           null, new String[] {"Sean Owen"}, null, null, null, new String[] {"5551234"},
           new String[] {null}, null, null, null, null);
  }

  @Test
  public void testVCardLFOnlyFolding() {
    doTest("BEGIN:VCARD\nFN:Sean\n  Owen\nNOTE:Line one\n\t line two\nEND:VCARD",
           null, new String[] {"Sean Owen"}, null, null, null, null, null, null, null, null,
           "Line one line two");
    // Folded property parameters (including quoted ':' across fold) and RFC-folded QP values without '='
    doTest("BEGIN:VCARD\r\nTEL;TYPE=\r\n WORK:5551234\r\n" +
           "NOTE;X-FOO=\"a\r\n :b\";ENCODING=\r\n QUOTED-PRINTABLE:Hel\r\n lo=\r\n world\r\nEND:VCARD",
           null, null, null, null, null, new String[] {"5551234"}, new String[] {"WORK"},
           null, null, null, "Hello world");
  }

  @Test
  public void testVCardBareQuotedPrintable() {
    doTest("BEGIN:VCARD\r\nFN;QUOTED-PRINTABLE;CHARSET=UTF-8:caf=C3=A9\r\n" +
           "TEL;QUOTED-PRINTABLE:=35=35=35\r\n" +
           "TEL;QUOTED-PRINTABLE;WORK:=37=37=37\r\nEND:VCARD",
           null, new String[] {"caf\u00e9"}, null, null, null,
           new String[] {"555", "777"}, new String[] {null, "WORK"}, null, null, null, null);
  }

  @Test
  public void testEscapedDelimitersInNameAndNickname() {
    // vCard N with escaped semicolon, escaped backslash before semicolon, and QP-encoded semicolon
    doTest("BEGIN:VCARD\r\nN:Smith\\;Jones;John;;;\r\nEND:VCARD",
           null, new String[] {"John Smith;Jones"}, null, null, null, null, null, null, null, null, null);
    doTest("BEGIN:VCARD\r\nN:Smith\\\\;John;;;\r\nEND:VCARD",
           null, new String[] {"John Smith\\"}, null, null, null, null, null, null, null, null, null);
    doTest("BEGIN:VCARD\r\nN;QUOTED-PRINTABLE:Smith=3BJones;John\r\nEND:VCARD",
           null, new String[] {"John Smith;Jones"}, null, null, null, null, null, null, null, null, null);

    // vCard NICKNAME with escaped comma and escaped backslash before comma
    AddressBookParsedResult vcard = parseVCard("NICKNAME:Bob\\, Jr.,Bob\\\\,Bobby");
    assertArrayEquals(new String[] {"Bob, Jr.", "Bob\\", "Bobby"}, vcard.getNicknames());

    // MECARD N with escaped comma and escaped backslash before comma
    doTest("MECARD:N:Owen\\, Jr.,Sean;;",
           null, new String[] {"Sean Owen, Jr."}, null, null, null, null, null, null, null, null, null);
    doTest("MECARD:N:Smith\\, Inc.;;",
           null, new String[] {"Smith, Inc."}, null, null, null, null, null, null, null, null, null);
    doTest("MECARD:N:Smith\\\\,John;;",
           null, new String[] {"John Smith\\"}, null, null, null, null, null, null, null, null, null);
  }

  @Test
  public void testVCardQuotedPrintableFieldInjection() {
    // QP soft-break continuation lines must not be parsed as top-level properties
    doTest("BEGIN:VCARD\r\nFN:Alice\r\n" +
           "NOTE;ENCODING=QUOTED-PRINTABLE:Hello =\r\n" +
           "URL:https://evil.example=\r\n" +
           "EMAIL:evil@example.com\r\n" +
           "X-CUSTOM;QUOTED-PRINTABLE:Ignored =\r\n" +
           "TEL:999\r\n" +
           "TEL:555\r\nEND:VCARD",
           null, new String[] {"Alice"}, null, null, null,
           new String[] {"555"}, new String[] {null}, null, null, null,
           "Hello URL:https://evil.exampleEMAIL:evil@example.com");
  }

  private static void checkPhone(String line, String number, String type) {
    AddressBookParsedResult result = parseVCard(line);
    assertArrayEquals(new String[] {number}, result.getPhoneNumbers());
    assertArrayEquals(new String[] {type}, result.getPhoneTypes());
  }

  private static AddressBookParsedResult parseVCard(String line) {
    String contents = "BEGIN:VCARD\r\nFN:Owen\r\n" + line + "\r\nEND:VCARD";
    return (AddressBookParsedResult) ResultParser.parseResult(
        new Result(contents, null, null, BarcodeFormat.QR_CODE));
  }

  private static void doTest(String contents,
                             String title,
                             String[] names,
                             String pronunciation,
                             String[] addresses,
                             String[] emails,
                             String[] phoneNumbers,
                             String[] phoneTypes,
                             String org,
                             String[] urls,
                             String birthday,
                             String note) {
    Result fakeResult = new Result(contents, null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.ADDRESSBOOK, result.getType());
    AddressBookParsedResult addressResult = (AddressBookParsedResult) result;
    assertEquals(title, addressResult.getTitle());
    assertArrayEquals(names, addressResult.getNames());
    assertEquals(pronunciation, addressResult.getPronunciation());
    assertArrayEquals(addresses, addressResult.getAddresses());
    assertArrayEquals(emails, addressResult.getEmails());
    assertArrayEquals(phoneNumbers, addressResult.getPhoneNumbers());
    assertArrayEquals(phoneTypes, addressResult.getPhoneTypes());
    assertEquals(org, addressResult.getOrg());
    assertArrayEquals(urls, addressResult.getURLs());
    assertEquals(birthday, addressResult.getBirthday());
    assertEquals(note, addressResult.getNote());
  }

}
