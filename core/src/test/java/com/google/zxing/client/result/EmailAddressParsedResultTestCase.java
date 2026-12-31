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
 * Tests {@link EmailAddressParsedResult}.
 *
 * @author Sean Owen
 */
public final class EmailAddressParsedResultTestCase extends Assert {

  @Test
  public void testEmailAddresses() {
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress(null));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress(""));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123.365.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("abc.def.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@abcd.c"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@abcd"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@ab,cd.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@ab#cd.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@ab!#cd.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@ab_cd.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@-abcd.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@abcd-.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@abcd.c-m"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("Contact us at support@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a\r\nb@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a\u0000b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a\u007Fb@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a@b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a/b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a?b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a#b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a,b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a;b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a\"b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a\\b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a(b)@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a[b]@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("<a@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("a>b@example.com"));
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("mailto:a@example.com"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@abcd.com"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("123@ab-cd.com"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("abc.456@ab-cd.com"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("abc.456@ab-cd.BB-EZ-12.com"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("bill+ietf_1@example.org"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("建設省.456@ab-cd.com"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("abc.Z456@ab-Cd9Z.co"));
    assertTrue(EmailDoCoMoResultParser.isBasicallyValidEmailAddress("建設省.aZ456@Ab-cd9Z.co"));
  }

  // A long run of address characters that never completes a valid domain must be rejected
  // quickly; the previous pattern backtracked super-linearly on such input.
  @Test(timeout = 5000L)
  public void testNoCatastrophicBacktracking() {
    StringBuilder sb = new StringBuilder("x@");
    for (int i = 0; i < 5000; i++) {
      sb.append('a');
    }
    assertFalse(EmailDoCoMoResultParser.isBasicallyValidEmailAddress(sb.toString()));
  }

  @Test
  public void testEmailAddress() {
    doTest("srowen@example.org", "srowen@example.org", null, null);
    doTest("mailto:srowen@example.org", "srowen@example.org", null, null);
  }

  
  @Test
  public void testEmailAddressWithPlus() {
    doTest("mailto:bill+ietf@example.org", "bill+ietf@example.org", null, null);
    doTest("mailto:bill%2Bietf@example.org", "bill+ietf@example.org", null, null);
    doTest("mailto:?to=bill+ietf@example.org&cc=bob+ietf@example.org&bcc=carol+ietf@example.org&subject=foo+bar",
           new String[] {"bill+ietf@example.org"},
           new String[] {"bob+ietf@example.org"},
           new String[] {"carol+ietf@example.org"},
           "foo bar",
           null);
    doTest("mailto:bill+ietf@example.org?body=foo+bar",
           new String[] {"bill+ietf@example.org"},
           null, null, null,
           "foo bar");
    doTest("mailto:?to=bill%2Bietf@example.org&cc=bob%2Bietf@example.org&bcc=carol%2Bietf@example.org",
           new String[] {"bill+ietf@example.org"},
           new String[] {"bob+ietf@example.org"},
           new String[] {"carol+ietf@example.org"},
           null, null);
    doTest("mailto:bill+ietf@example.org,bob+ietf@example.org",
           new String[] {"bill+ietf@example.org", "bob+ietf@example.org"},
           null, null, null, null);
    doTest("mailto:?to=bill+ietf@example.org,bob+ietf@example.org&cc=carol+ietf@example.org,dave+ietf@example.org"
               + "&bcc=erin+ietf@example.org,frank+ietf@example.org",
           new String[] {"bill+ietf@example.org", "bob+ietf@example.org"},
           new String[] {"carol+ietf@example.org", "dave+ietf@example.org"},
           new String[] {"erin+ietf@example.org", "frank+ietf@example.org"},
           null, null);
  }

  @Test
  public void testTos() {
    doTest("mailto:srowen@example.org,bob@example.org",
           new String[] {"srowen@example.org", "bob@example.org"},
           null, null, null, null);
    doTest("mailto:?to=srowen@example.org,bob@example.org",
           new String[] {"srowen@example.org", "bob@example.org"},
           null, null, null, null);
  }

  @Test
  public void testCCs() {
    doTest("mailto:?cc=srowen@example.org",
           null,
           new String[] {"srowen@example.org"},
           null, null, null);
    doTest("mailto:?cc=srowen@example.org,bob@example.org",
           null,
           new String[] {"srowen@example.org", "bob@example.org"},
           null, null, null);
  }

  @Test
  public void testBCCs() {
    doTest("mailto:?bcc=srowen@example.org",
           null, null,
           new String[] {"srowen@example.org"},
           null, null);
    doTest("mailto:?bcc=srowen@example.org,bob@example.org",
           null, null,
           new String[] {"srowen@example.org", "bob@example.org"},
           null, null);
  }

  @Test
  public void testAll() {
    doTest("mailto:bob@example.org?cc=foo@example.org&bcc=srowen@example.org&subject=baz&body=buzz",
           new String[] {"bob@example.org"},
           new String[] {"foo@example.org"},
           new String[] {"srowen@example.org"},
           "baz",
           "buzz");
  }

  @Test
  public void testFieldNamesAreCaseInsensitive() {
    doTest("mailto:bob@example.org?Cc=foo@example.org&Bcc=srowen@example.org&Subject=Baz&Body=Buzz",
           new String[] {"bob@example.org"},
           new String[] {"foo@example.org"},
           new String[] {"srowen@example.org"},
           "Baz",
           "Buzz");
    doTest("MAILTO:?TO=bob+ietf@example.org&CC=foo+ietf@example.org&BCC=srowen@example.org&SUBJECT=BAZ&BODY=BUZZ",
           new String[] {"bob+ietf@example.org"},
           new String[] {"foo+ietf@example.org"},
           new String[] {"srowen@example.org"},
           "BAZ",
           "BUZZ");
  }

  @Test
  public void testEmailDocomo() {
    doTest("MATMSG:TO:srowen@example.org;;", "srowen@example.org", null, null);
    doTest("MATMSG:TO:srowen@example.org;SUB:Stuff;;", "srowen@example.org", "Stuff", null);
    doTest("MATMSG:TO:srowen@example.org;SUB:Stuff;BODY:This is some text;;", "srowen@example.org",
        "Stuff", "This is some text");
  }

  @Test
  public void testSMTP() {
    doTest("smtp:srowen@example.org", "srowen@example.org", null, null);
    doTest("SMTP:srowen@example.org", "srowen@example.org", null, null);
    doTest("smtp:srowen@example.org:foo", "srowen@example.org", "foo", null);
    doTest("smtp:srowen@example.org:foo:bar", "srowen@example.org", "foo", "bar");
  }

  @Test
  public void testNotEmailAddress() {
    doTestNotEmail("Contact us at support@example.com");
    doTestNotEmail("Hello\nsupport@example.com");
    doTestNotEmail("a@b@example.com");
    doTestNotEmail("MATMSG:TO:a\r\nb@example.com;;");
    doTestNotEmail("MATMSG:TO:a@b@example.com;;");
  }

  private static void doTestNotEmail(String contents) {
    Result fakeResult = new Result(contents, null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.TEXT, result.getType());
    assertEquals(contents, result.getDisplayResult());
  }

  private static void doTest(String contents,
                             String to,
                             String subject,
                             String body) {
    doTest(contents, new String[] {to}, null, null, subject, body);
  }

  private static void doTest(String contents,
                             String[] tos,
                             String[] ccs,
                             String[] bccs,
                             String subject,
                             String body) {
    Result fakeResult = new Result(contents, null, null, BarcodeFormat.QR_CODE);
    ParsedResult result = ResultParser.parseResult(fakeResult);
    assertSame(ParsedResultType.EMAIL_ADDRESS, result.getType());
    EmailAddressParsedResult emailResult = (EmailAddressParsedResult) result;
    assertArrayEquals(tos, emailResult.getTos());
    assertArrayEquals(ccs, emailResult.getCCs());
    assertArrayEquals(bccs, emailResult.getBCCs());
    assertEquals(subject, emailResult.getSubject());
    assertEquals(body, emailResult.getBody());
  }

}