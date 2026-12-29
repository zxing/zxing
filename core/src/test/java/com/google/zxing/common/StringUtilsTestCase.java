/*
 * Copyright 2012 ZXing authors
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

package com.google.zxing.common;

import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Random;

/**
 * Tests {@link StringUtils}.
 */
public final class StringUtilsTestCase extends Assert {

  @Test
  public void testRandom() {
    Random r = new Random(1234L);
    byte[] bytes = new byte[1000];
    r.nextBytes(bytes);
    assertEquals(Charset.defaultCharset(), StringUtils.guessCharset(bytes, null));
  }

  @Test
  public void testShortShiftJIS1() {
    // 金魚
    doTest(new byte[] { (byte) 0x8b, (byte) 0xe0, (byte) 0x8b, (byte) 0x9b, }, StringUtils.SHIFT_JIS_CHARSET, "SJIS");
  }

  @Test
  public void testShortISO885911() {
    // båd
    doTest(new byte[] { (byte) 0x62, (byte) 0xe5, (byte) 0x64, }, StandardCharsets.ISO_8859_1, "ISO8859_1");
  }

  @Test
  public void testShortISO885912() {
    // Öé! -- 0xD6 looks like a UTF-8 lead byte, but 0xE9 is not a continuation byte
    doTest(new byte[] { (byte) 0xd6, (byte) 0xe9, (byte) 0x21, }, StandardCharsets.ISO_8859_1, "ISO8859_1");
  }

  @Test
  public void testShortISO885913() {
    // Ää -- 0xC4 looks like a UTF-8 lead byte, but 0xE4 is not a continuation byte
    doTest(new byte[] { (byte) 0xc4, (byte) 0xe4, }, StandardCharsets.ISO_8859_1, "ISO8859_1");
  }

  @Test
  public void testShortUTF81() {
    // Español
    doTest(new byte[] { (byte) 0x45, (byte) 0x73, (byte) 0x70, (byte) 0x61, (byte) 0xc3,
                        (byte) 0xb1, (byte) 0x6f, (byte) 0x6c },
           StandardCharsets.UTF_8, "UTF8");
  }

  @Test
  public void testMixedShiftJIS1() {
    // Hello 金!
    doTest(new byte[] { (byte) 0x48, (byte) 0x65, (byte) 0x6c, (byte) 0x6c, (byte) 0x6f,
                        (byte) 0x20, (byte) 0x8b, (byte) 0xe0, (byte) 0x21, },
           StringUtils.SHIFT_JIS_CHARSET, "SJIS");
  }

  @Test
  public void testUTF16BE() {
    // 调压柜
    doTest(new byte[] { (byte) 0xFE, (byte) 0xFF, (byte) 0x8c, (byte) 0x03, (byte) 0x53, (byte) 0x8b,
                        (byte) 0x67, (byte) 0xdc, },
           StandardCharsets.UTF_16,
           StandardCharsets.UTF_16.name());
  }

  @Test
  public void testUTF16LE() {
    // 调压柜
    doTest(new byte[] { (byte) 0xFF, (byte) 0xFE, (byte) 0x03, (byte) 0x8c, (byte) 0x8b, (byte) 0x53,
                        (byte) 0xdc, (byte) 0x67, },
           StandardCharsets.UTF_16,
           StandardCharsets.UTF_16.name());
  }

  @Test
  public void testInvalidUTF8Overlong() {
    // 0xC0/0xC1 lead bytes are overlong in UTF-8; valid ISO-8859-1 should not be guessed as UTF-8
    doTest(new byte[] { (byte) 0xC0, (byte) 0xA0 }, StandardCharsets.ISO_8859_1, "ISO8859_1");
    doTest(new byte[] { (byte) 0xC1, (byte) 0xA0 }, StandardCharsets.ISO_8859_1, "ISO8859_1");
    // 0xE0 followed by 0x80..0x9F is overlong in UTF-8; valid Shift_JIS should fall back to SJIS
    doTest(new byte[] { (byte) 0xE0, (byte) 0x80, (byte) 0xB1 }, StringUtils.SHIFT_JIS_CHARSET, "SJIS");
    doTest(new byte[] { (byte) 0xE0, (byte) 0x9F, (byte) 0xB1 }, StringUtils.SHIFT_JIS_CHARSET, "SJIS");
  }

  @Test
  public void testInvalidUTF8Surrogate() {
    // 0xED followed by 0xA0..0xBF encodes a UTF-16 surrogate, not valid UTF-8
    doTest(new byte[] { (byte) 0xED, (byte) 0xA0, (byte) 0xA0 }, StandardCharsets.ISO_8859_1, "ISO8859_1");
  }

  @Test
  public void testInvalidUTF8AboveMaxCodePoint() {
    // 0xF4 followed by 0x90..0xBF and 0xF5..0xF7 leads are above U+10FFFF, not valid UTF-8
    doTest(new byte[] { (byte) 0xF4, (byte) 0xA0, (byte) 0xA1, (byte) 0xA2 }, StandardCharsets.ISO_8859_1, "ISO8859_1");
    doTest(new byte[] { (byte) 0xF5, (byte) 0xA0, (byte) 0xA1, (byte) 0xA2 }, StandardCharsets.ISO_8859_1, "ISO8859_1");
  }

  @Test
  public void testValidUTF8Boundaries() {
    // U+0080, U+0800, U+D7FF, U+10000, U+10FFFF
    doTest(new byte[] { (byte) 0xC2, (byte) 0x80 }, StandardCharsets.UTF_8, "UTF8");
    doTest(new byte[] { (byte) 0xE0, (byte) 0xA0, (byte) 0x80 }, StandardCharsets.UTF_8, "UTF8");
    doTest(new byte[] { (byte) 0xED, (byte) 0x9F, (byte) 0xBF }, StandardCharsets.UTF_8, "UTF8");
    doTest(new byte[] { (byte) 0xF0, (byte) 0x90, (byte) 0x80, (byte) 0x80 }, StandardCharsets.UTF_8, "UTF8");
    doTest(new byte[] { (byte) 0xF4, (byte) 0x8F, (byte) 0xBF, (byte) 0xBF }, StandardCharsets.UTF_8, "UTF8");
  }

  private static void doTest(byte[] bytes, Charset charset, String encoding) {
    Charset guessedCharset = StringUtils.guessCharset(bytes, null);
    String guessedEncoding = StringUtils.guessEncoding(bytes, null);
    assertEquals(charset, guessedCharset);
    assertEquals(encoding, guessedEncoding);
  }

  /**
   * Utility for printing out a string in given encoding as a Java statement, since it's better
   * to write that into the Java source file rather than risk character encoding issues in the
   * source file itself.
   *
   * @param args command line arguments
   */
  public static void main(String[] args) {
    String text = args[0];
    Charset charset = Charset.forName(args[1]);
    StringBuilder declaration = new StringBuilder();
    declaration.append("new byte[] { ");
    for (byte b : text.getBytes(charset)) {
      declaration.append("(byte) 0x");
      int value = b & 0xFF;
      if (value < 0x10) {
        declaration.append('0');
      }
      declaration.append(Integer.toHexString(value));
      declaration.append(", ");
    }
    declaration.append('}');
    System.out.println(declaration);
  }

}
