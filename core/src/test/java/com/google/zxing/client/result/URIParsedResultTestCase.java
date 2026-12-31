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
 * Tests {@link URIParsedResult}.
 *
 * @author Sean Owen
 */
public final class URIParsedResultTestCase extends Assert {

  @Test
  public void testBookmarkDocomo() {
    doTest("MEBKM:URL:google.com;;", "http://google.com", null);
    doTest("MEBKM:URL:http://google.com;;", "http://google.com", null);
    doTest("MEBKM:URL:google.com;TITLE:Google;", "http://google.com", "Google");
    doTest("\ufeffMEBKM:URL:google.com;TITLE:Google;", "http://google.com", "Google");
    doTestNotUri("MEBKM:URL:http://google.com@evil.com;;");
    doTestNotUri("MEBKM:URL:https://@yourbank.com@evil.com;;");
    doTestNotUri("MEBKM:URL:user@evil.com;;");
  }

  @SuppressWarnings("checkstyle:lineLength")
  @Test
  public void testURI() {
    doTest("google.com", "http://google.com", null);
    doTest("123.com", "http://123.com", null);
    doTest("http://google.com", "http://google.com", null);
    doTest("https://google.com", "https://google.com", null);
    doTest("google.com:443", "http://google.com:443", null);
    doTest("en.wikipedia.org/wiki/Help:Contents", "http://en.wikipedia.org/wiki/Help:Contents", null);
    doTest("google.com/search?q=a:b", "http://google.com/search?q=a:b", null);
    doTest("google.com?q=a:b", "http://google.com?q=a:b", null);
    // A bare host followed by '#' is not recognized as a URI, so the fragment case uses the URL: prefix
    doTest("URL:google.com#a:b", "http://google.com#a:b", null);
    doTest("google.com:8080/a:b", "http://google.com:8080/a:b", null);
    doTest("google.com:8080?q=1", "http://google.com:8080?q=1", null);
    doTest("google.com:8080#frag", "http://google.com:8080#frag", null);
    doTest("URL:google.com:8080#frag", "http://google.com:8080#frag", null);
    doTest("http://google.com/a:b", "http://google.com/a:b", null);
    doTest("https://www.google.com/calendar/hosted/google.com/embed?mode=AGENDA&force_login=true&src=google.com_726f6f6d5f6265707075@resource.calendar.google.com",
           "https://www.google.com/calendar/hosted/google.com/embed?mode=AGENDA&force_login=true&src=google.com_726f6f6d5f6265707075@resource.calendar.google.com",
           null);
    doTest("otpauth://remoteaccess?devaddr=00%a1b2%c3d4&devname=foo&key=bar",
           "otpauth://remoteaccess?devaddr=00%a1b2%c3d4&devname=foo&key=bar",
           null);
    doTest("otpauth://totp/Example:alice@google.com?secret=JBSWY3DPEHPK3PXP&issuer=Example",
           "otpauth://totp/Example:alice@google.com?secret=JBSWY3DPEHPK3PXP&issuer=Example",
           null);
    doTest("https://example.com?email=alice@example.com",
           "https://example.com?email=alice@example.com",
           null);
    doTest("https://example.com#alice@example.com",
           "https://example.com#alice@example.com",
           null);
    doTest("https://example.com/events?time=12:00&email=alice@example.com",
           "https://example.com/events?time=12:00&email=alice@example.com",
           null);
    doTest("example.com/invite?email=alice@example.com",
           "http://example.com/invite?email=alice@example.com",
           null);
    doTest("example.com?email=alice@example.com",
           "http://example.com?email=alice@example.com",
           null);
    doTest("s3://amazon.com:8123", "s3://amazon.com:8123", null);
    doTest("HTTP://R.BEETAGG.COM/?12345", "HTTP://R.BEETAGG.COM/?12345", null);
  }

  @Test
  public void testNotURI() {
    doTestNotUri("google.c");
    doTestNotUri(".com");
    doTestNotUri(":80/");
    doTestNotUri("ABC,20.3,AB,AD");
    doTestNotUri("http://google.com?q=foo bar");
    doTestNotUri("12756.501");
    doTestNotUri("google.50");
    doTestNotUri("foo.bar.bing.baz.foo.bar.bing.baz");
    // Comma is not a valid RFC 3986 URI scheme character
    doTestNotUri("foo,bar:baz");
    doTestNotUri("A,B:123");
    // URL:/URI: and URLTO: must also reject malicious URIs (including post-massage user@host)
    doTestNotUri("URL:http://google.com@evil.com");
    doTestNotUri("URL:https://@yourbank.com@evil.com");
    doTestNotUri("URI:user@evil.com");
    doTestNotUri("URLTO:title:http://google.com@evil.com");
    doTestNotUri("URLTO:title:https://@yourbank.com@evil.com");
    doTestNotUri("urlto:title:http://google.com@evil.com");
    doTestNotUri("URLTO:title:user@evil.com");
  }

  // A long run of characters that never forms a URI at the start must be rejected quickly;
  // find() rescanned from every position and was quadratic on such input.
  @Test(timeout = 5000L)
  public void testNoQuadraticScanning() {
    StringBuilder sb = new StringBuilder(200000);
    for (int i = 0; i < 200000; i++) {
      sb.append('a');
    }
    assertFalse(URIResultParser.isBasicallyValidURI(sb.toString()));
  }

  // A scheme followed by a long run of ':' must be checked quickly; ':' is a member of the userinfo
  // class, so the find() of the user-in-host regex backtracked quadratically on such input.
  @Test(timeout = 5000L)
  public void testNoQuadraticMaliciousScanning() {
    StringBuilder sb = new StringBuilder(200007);
    sb.append("http://");
    for (int i = 0; i < 200000; i++) {
      sb.append(':');
    }
    assertFalse(URIResultParser.isPossiblyMaliciousURI(sb.toString()));
  }

  @Test
  public void testURLTO() {
    doTest("urlto::bar.com", "http://bar.com", null);
    doTest("urlto::http://bar.com", "http://bar.com", null);
    doTest("urlto:foo:bar.com", "http://bar.com", "foo");
  }

  @Test
  public void testGarbage() {
    doTestNotUri("Da65cV1g^>%^f0bAbPn1CJB6lV7ZY8hs0Sm:DXU0cd]GyEeWBz8]bUHLB");
    doTestNotUri("DEA\u0003\u0019M\u0006\u0000\b√•\u0000¬áHO\u0000X$\u0001\u0000\u001Fwfc\u0007!√æ¬ì¬ò" +
                 "\u0013\u0013¬æZ{√π√é√ù√ö¬óZ¬ß¬®+y_zb√±k\u00117¬∏\u000E¬Ü√ú\u0000\u0000\u0000\u0000" +
                 "\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000" +
                 "\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000¬£.ux");
  }

  @Test
  public void testIsPossiblyMalicious() {
    doTestIsPossiblyMalicious("http://google.com", false);
    doTestIsPossiblyMalicious("http://google.com@evil.com", true);
    doTestIsPossiblyMalicious("http://google.com:@evil.com", true);
    doTestIsPossiblyMalicious("https://@yourbank.com@evil.com", true);
    doTestIsPossiblyMalicious("https://@yourbank.com:@evil.com", true);
    doTestIsPossiblyMalicious("https://@evil.com", true);
    doTestIsPossiblyMalicious("http:/@yourbank.com@evil.com", true);
    doTestIsPossiblyMalicious("http:yourbank.com@evil.com", true);
    doTestIsPossiblyMalicious("http:@yourbank.com@evil.com", true);
    doTestIsPossiblyMalicious("google.com:@evil.com", false);
    doTestIsPossiblyMalicious("https://google.com:443", false);
    doTestIsPossiblyMalicious("https://google.com:443/", false);
    doTestIsPossiblyMalicious("https://evil@google.com:443", true);
    doTestIsPossiblyMalicious("http://user:pass@evil.com", true);
    doTestIsPossiblyMalicious("http://google.com/foo@bar", false);
    doTestIsPossiblyMalicious("http://google.com:8080/path@x", false);
    doTestIsPossiblyMalicious("http://google.com/@@", false);
  }

  @Test
  public void testMaliciousUnicode() {
    doTestIsPossiblyMalicious("https://google.com\u2215.evil.com/stuff", true);
    doTestIsPossiblyMalicious("\u202ehttps://dylankatz.com/moc.elgoog.www//:sptth", true);
  }

  @Test
  public void testExotic() {
    doTest("bitcoin:mySD89iqpmptrK3PhHFW9fa7BXiP7ANy3Y", "bitcoin:mySD89iqpmptrK3PhHFW9fa7BXiP7ANy3Y", null);
    doTest("BTCTX:-TC4TO3$ZYZTC5NC83/SYOV+YGUGK:$BSF0P8/STNTKTKS.V84+JSA$LB+EHCG+8A725.2AZ-NAVX3VBV5K4MH7UL2.2M:" +
               "F*M9HSL*$2P7T*FX.ZT80GWDRV0QZBPQ+O37WDCNZBRM3EQ0S9SZP+3BPYZG02U/LA*89C2U.V1TS.CT1VF3DIN*HN3W-O-" +
               "0ZAKOAB32/.8:J501GJJTTWOA+5/6$MIYBERPZ41NJ6-WSG/*Z48ZH*LSAOEM*IXP81L:$F*W08Z60CR*C*P.JEEVI1F02J07L6+" +
               "W4L1G$/IC*$16GK6A+:I1-:LJ:Z-P3NW6Z6ADFB-F2AKE$2DWN23GYCYEWX9S8L+LF$VXEKH7/R48E32PU+A:9H:8O5",
           "BTCTX:-TC4TO3$ZYZTC5NC83/SYOV+YGUGK:$BSF0P8/STNTKTKS.V84+JSA$LB+EHCG+8A725.2AZ-NAVX3VBV5K4MH7UL2.2M:" +
               "F*M9HSL*$2P7T*FX.ZT80GWDRV0QZBPQ+O37WDCNZBRM3EQ0S9SZP+3BPYZG02U/LA*89C2U.V1TS.CT1VF3DIN*HN3W-O-" +
               "0ZAKOAB32/.8:J501GJJTTWOA+5/6$MIYBERPZ41NJ6-WSG/*Z48ZH*LSAOEM*IXP81L:$F*W08Z60CR*C*P.JEEVI1F02J07L6+" +
               "W4L1G$/IC*$16GK6A+:I1-:LJ:Z-P3NW6Z6ADFB-F2AKE$2DWN23GYCYEWX9S8L+LF$VXEKH7/R48E32PU+A:9H:8O5",
           null);
    doTest("opc.tcp://test.samplehost.com:4841", "opc.tcp://test.samplehost.com:4841", null);
  }

  private static void doTest(String contents, String uri, String title) {
    Result fakeResult = new Result(contents, null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.URI, result.getType());
    URIParsedResult uriResult = (URIParsedResult) result;
    assertEquals(uri, uriResult.getURI());
    assertEquals(title, uriResult.getTitle());
  }

  private static void doTestNotUri(String text) {
    Result fakeResult = new Result(text, null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.TEXT, result.getType());
    assertEquals(text, result.getDisplayResult());
  }

  private static void doTestIsPossiblyMalicious(String uri, boolean malicious) {
    Result fakeResult = new Result(uri, null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(malicious ? ParsedResultType.TEXT : ParsedResultType.URI, result.getType());
  }

}
