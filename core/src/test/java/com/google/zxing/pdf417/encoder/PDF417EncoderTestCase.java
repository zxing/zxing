/*
 * Copyright (C) 2014 ZXing authors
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

package com.google.zxing.pdf417.encoder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.Writer;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.pdf417.PDF417Writer;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.junit.Assert;
import org.junit.Test;

/**
 * Tests {@link PDF417HighLevelEncoder}.
 */
public final class PDF417EncoderTestCase extends Assert {

  private static final String PDF417PFX = "\u039f\u001A\u0385";

  @Test
  public void testEncodeAuto() throws Exception {
    String input = "ABCD";
    assertEquals(PDF417PFX + input, checkEncodeAutoWithSpecialChars(input, Compaction.AUTO));
  }
  
  @Test
  public void testEncodeAutoWithSpecialChars() throws Exception {
    // Just check if this does not throw an exception
    checkEncodeAutoWithSpecialChars("1%§s ?aG$", Compaction.AUTO);
    checkEncodeAutoWithSpecialChars("日本語", Compaction.AUTO);
    checkEncodeAutoWithSpecialChars("₸ 5555", Compaction.AUTO);
    checkEncodeAutoWithSpecialChars("€ 123,45", Compaction.AUTO);
    checkEncodeAutoWithSpecialChars("€ 123,45", Compaction.BYTE);
    checkEncodeAutoWithSpecialChars("123,45", Compaction.TEXT);

    // Greek alphabet
    Charset cp437 = Charset.forName("IBM437");
    assertNotNull(cp437);
    byte[] cp437Array = {(byte) 224,(byte) 225,(byte) 226,(byte) 227,(byte) 228}; //αßΓπΣ
    String greek = new String(cp437Array, cp437);
    assertEquals("αßΓπΣ", greek);
    checkEncodeAutoWithSpecialChars(greek, Compaction.AUTO);
    checkEncodeAutoWithSpecialChars(greek, Compaction.BYTE);
    PDF417HighLevelEncoder.encodeHighLevel(greek, Compaction.AUTO, cp437, true);
    PDF417HighLevelEncoder.encodeHighLevel(greek, Compaction.AUTO, cp437, false);
    
    try {
      // detect when a TEXT Compaction is applied to a non text input
      checkEncodeAutoWithSpecialChars("€ 123,45", Compaction.TEXT);
      fail("Expected WriterException");
    } catch (WriterException e) {
      assertNotNull(e.getMessage());
      assertTrue(e.getMessage().contains("8364"));
      assertTrue(e.getMessage().contains("Compaction.TEXT"));
      assertTrue(e.getMessage().contains("Compaction.AUTO"));
    }
    
    try {
      // detect when a TEXT Compaction is applied to a non text input
      String input = "Hello! " + (char) 128;
      checkEncodeAutoWithSpecialChars(input, Compaction.TEXT);
      fail("Expected WriterException");
    } catch (WriterException e) {
      assertNotNull(e.getMessage());
      assertTrue(e.getMessage().contains("128"));
      assertTrue(e.getMessage().contains("Compaction.TEXT"));
      assertTrue(e.getMessage().contains("Compaction.AUTO"));
    }

    try {
      // detect when a TEXT Compaction is applied to a non text input
      // https://github.com/zxing/zxing/issues/1761
      String content = "€ 123,45";
      Map<EncodeHintType, Object> hints = new HashMap<>();
      hints.put(EncodeHintType.ERROR_CORRECTION, 4);
      hints.put(EncodeHintType.PDF417_DIMENSIONS, new Dimensions(7, 7, 1, 300));
      hints.put(EncodeHintType.MARGIN, 0);
      hints.put(EncodeHintType.CHARACTER_SET, "ISO-8859-15");
      hints.put(EncodeHintType.PDF417_COMPACTION, Compaction.TEXT);
      
      (new MultiFormatWriter()).encode(content, BarcodeFormat.PDF_417, 200, 100, hints);
      fail("Expected WriterException");
    } catch (WriterException e) {
      assertNotNull(e.getMessage());
      assertTrue(e.getMessage().contains("8364"));
      assertTrue(e.getMessage().contains("Compaction.TEXT"));
      assertTrue(e.getMessage().contains("Compaction.AUTO"));
    }
  }
  
  @Test
  public void testEncodeAutoWithSupplementaryChars() throws Exception {
    // Characters outside the BMP are surrogate pairs in Java; they must be byte-compacted as a whole
    String input = "a\uD83D\uDE00b\uD840\uDC0B";
    String encoded = checkEncodeAutoWithSpecialChars(input, Compaction.AUTO);
    assertEquals(checkEncodeAutoWithSpecialChars(input, Compaction.BYTE), encoded);

    // Mixed text/byte/numeric compaction transitions around supplementary characters
    assertNotNull(checkEncodeAutoWithSpecialChars("hello\uD83D\uDE001234567890123\uD840\uDC0B", Compaction.AUTO));

    Map<EncodeHintType, Object> hints = new HashMap<>();
    hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
    BitMatrix matrix = new PDF417Writer().encode(input, BarcodeFormat.PDF_417, 200, 100, hints);
    assertNotNull(matrix);

    // Valid surrogate pair with a charset that cannot encode it must be rejected with the full code point
    try {
      PDF417HighLevelEncoder.encodeHighLevel(input, Compaction.AUTO, StandardCharsets.ISO_8859_1, false);
      fail("Expected WriterException for non-encodable supplementary character");
    } catch (WriterException expected) {
      assertTrue(expected.getMessage().contains("128512"));
    }

    // Lone or reversed surrogates must still be rejected even with UTF-8
    for (String bad : new String[] { "a\uD83D", "\uD83Da", "a\uDE00", "\uDE00\uD83D" }) {
      try {
        checkEncodeAutoWithSpecialChars(bad, Compaction.AUTO);
        fail("Expected WriterException for lone surrogate");
      } catch (WriterException expected) {
        // expected
      }
    }
  }

  public String checkEncodeAutoWithSpecialChars(String input, Compaction compaction) throws Exception {
    return PDF417HighLevelEncoder.encodeHighLevel(input, compaction, StandardCharsets.UTF_8, false);
  }

  @Test
  public void testCheckCharset() throws Exception {
    String input = "Hello!";
    String errorMessage = UUID.randomUUID().toString();
    
    // no exception
    PDF417HighLevelEncoder.checkCharset(input,255,errorMessage);
    PDF417HighLevelEncoder.checkCharset(input,1255,errorMessage);
    PDF417HighLevelEncoder.checkCharset(input,111,errorMessage);
    
    try {
      // should throw an exception for character 'o' because it exceeds upper limit 110
      PDF417HighLevelEncoder.checkCharset(input,110,errorMessage);
      fail("Expected WriterException");
    } catch (WriterException e) {
      assertNotNull(e.getMessage());
      assertTrue(e.getMessage().contains("111"));
      assertTrue(e.getMessage().contains(errorMessage));
    }
  }
  
  @Test
  public void testEncodeIso88591WithSpecialChars() throws Exception {
    // Just check if this does not throw an exception
    PDF417HighLevelEncoder.encodeHighLevel("asdfg§asd", Compaction.AUTO, StandardCharsets.ISO_8859_1, false);
  }

  @Test
  public void testEncodeText() throws Exception {
    String encoded = PDF417HighLevelEncoder.encodeHighLevel(
        "ABCD", Compaction.TEXT, StandardCharsets.UTF_8, false);
    assertEquals("Ο\u001A\u0001?", encoded);
  }

  @Test
  public void testEncodeTextOmitsECI() throws Exception {
    // autoECI=true never needs an ECI for Text Compaction, whose input is plain ASCII
    for (Charset charset : new Charset[] { StandardCharsets.UTF_8, StandardCharsets.UTF_16BE }) {
      assertEquals("\u0001?", PDF417HighLevelEncoder.encodeHighLevel("ABCD", Compaction.TEXT, charset, true));
    }

    // ECI 25 (UTF-16BE) must not precede Text or Numeric Compaction
    assertEquals("\u0001?", PDF417HighLevelEncoder.encodeHighLevel(
        "ABCD", Compaction.TEXT, StandardCharsets.UTF_16BE, false));
    assertEquals("\u0386\f\u01b2", PDF417HighLevelEncoder.encodeHighLevel(
        "1234", Compaction.NUMERIC, StandardCharsets.UTF_16BE, false));
  }

  @Test
  public void testEncodeTextLatchesToPunctuationAfterOffset() throws Exception {
    // Text that does not start the message must still latch to punctuation, rather than shift per character
    String text = PDF417HighLevelEncoder.encodeHighLevel("A1;;;;", Compaction.AUTO, null, false);
    String numericThenText =
        PDF417HighLevelEncoder.encodeHighLevel("1234567890123A1;;;;", Compaction.AUTO, null, false);
    assertTrue(numericThenText.endsWith((char) 900 + text));
  }

  @Test
  public void testEncodeAutoUTF16BERejectsLoneSurrogates() throws Exception {
    for (String bad : new String[] { "a\uD83D", "\uD83Da", "a\uDE00", "\uDE00\uD83D" }) {
      try {
        PDF417HighLevelEncoder.encodeHighLevel(bad, Compaction.AUTO, StandardCharsets.UTF_16BE, false);
        fail("Expected WriterException for lone surrogate");
      } catch (WriterException expected) {
        // expected
      }
    }
  }

  @Test
  public void testEncodeTextRejectsControlChars() throws Exception {
    // Tab, LF, CR, and printable ASCII 32..126 are valid in PDF417 Text Compaction
    PDF417HighLevelEncoder.encodeHighLevel("\t\n\r ~", Compaction.TEXT, StandardCharsets.UTF_8, false);

    for (String bad : new String[] { "\u0000A", "A\u0000", "\u0007", "\u007f" }) {
      try {
        PDF417HighLevelEncoder.encodeHighLevel(bad, Compaction.TEXT, StandardCharsets.UTF_8, false);
        fail("Expected WriterException for control char input");
      } catch (WriterException expected) {
        assertTrue(expected.getMessage().contains("Compaction.TEXT"));
        assertTrue(expected.getMessage().contains("Compaction.AUTO"));
      }
    }
  }

  @Test
  public void testEncodeNumeric() throws Exception {
    String encoded = PDF417HighLevelEncoder.encodeHighLevel(
        "1234", Compaction.NUMERIC, StandardCharsets.UTF_8, false);
    assertEquals("\u039f\u001A\u0386\f\u01b2", encoded);

    // autoECI=true with UTF-8 and UTF-16BE must not crash on leading ECI or multi-byte code units
    String autoUtf8 = PDF417HighLevelEncoder.encodeHighLevel(
        "1234", Compaction.NUMERIC, StandardCharsets.UTF_8, true);
    String autoUtf16 = PDF417HighLevelEncoder.encodeHighLevel(
        "1234", Compaction.NUMERIC, StandardCharsets.UTF_16BE, true);
    assertEquals("\u0386\f\u01b2", autoUtf8);
    assertEquals("\u0386\f\u01b2", autoUtf16);

    // Non-ASCII digits and non-digit characters must be rejected with WriterException
    for (String bad : new String[] { "123A", "-123", "12 34", "\u0661\u0662" }) {
      try {
        PDF417HighLevelEncoder.encodeHighLevel(bad, Compaction.NUMERIC, StandardCharsets.UTF_8, false);
        fail("Expected WriterException for non-ASCII-digit input: " + bad);
      } catch (WriterException expected) {
        assertTrue(expected.getMessage().contains("Compaction.NUMERIC"));
        assertTrue(expected.getMessage().contains("Compaction.AUTO"));
      }
    }
  }

  @Test
  public void testEncodeByte() throws Exception {
    String encoded = PDF417HighLevelEncoder.encodeHighLevel(
        "abcd", Compaction.BYTE, StandardCharsets.UTF_8, false);
    assertEquals("\u039f\u001A\u0385abcd", encoded);
  }

  @Test
  public void testEncodeByteRejectsUnmappableAndLoneSurrogates() throws Exception {
    // Explicit charset with unmappable characters must fail instead of silently substituting '?'
    for (String unmappable : new String[] { "\u20ac", "\u65e5\u672c\u8a9e", "a\uD83D\uDE00" }) {
      try {
        PDF417HighLevelEncoder.encodeHighLevel(unmappable, Compaction.BYTE, StandardCharsets.ISO_8859_1, false);
        fail("Expected WriterException for unmappable input in ISO-8859-1");
      } catch (WriterException expected) {
        // expected
      }
    }

    // Lone or reversed surrogates must be rejected in Compaction.BYTE even for UTF charsets
    for (Charset charset : new Charset[] {
        StandardCharsets.ISO_8859_1, StandardCharsets.UTF_8, StandardCharsets.UTF_16BE }) {
      for (String bad : new String[] { "a\uD83D", "\uD83Da", "a\uDE00", "\uDE00\uD83D" }) {
        try {
          PDF417HighLevelEncoder.encodeHighLevel(bad, Compaction.BYTE, charset, false);
          fail("Expected WriterException for lone surrogate in " + charset);
        } catch (WriterException expected) {
          // expected
        }
      }
    }
  }

  @Test
  public void testEncodeAutoECIRejectsLoneSurrogates() throws Exception {
    // Valid supplementary characters still encode under autoECI
    for (Compaction compaction : new Compaction[] { Compaction.AUTO, Compaction.BYTE }) {
      assertNotNull(PDF417HighLevelEncoder.encodeHighLevel("a\uD83D\uDE00b", compaction, null, true));
    }

    // Lone or reversed surrogates must throw WriterException instead of IllegalStateException
    for (Compaction compaction : new Compaction[] { Compaction.AUTO, Compaction.BYTE }) {
      for (String bad : new String[] { "a\uD83D", "\uD83Da", "a\uDE00", "\uDE00\uD83D" }) {
        try {
          PDF417HighLevelEncoder.encodeHighLevel(bad, compaction, null, true);
          fail("Expected WriterException for lone surrogate with autoECI and " + compaction);
        } catch (WriterException expected) {
          // expected
        }
      }
    }
  }

  @Test(expected = WriterException.class)
  public void testEncodeEmptyString() throws Exception {
    PDF417HighLevelEncoder.encodeHighLevel("", Compaction.AUTO, null, false);
  }

  @Test
  public void testDimensions() throws Exception {
    // test https://github.com/zxing/zxing/issues/1831
    String input = "0000000001000000022200000003330444400888888881010101010";
    testDimensions(input, new Dimensions(1,  30,  7, 10));
    testDimensions(input, new Dimensions(1,  40,  1,  7));
    testDimensions(input, new Dimensions(10, 30,  1,  5));
    testDimensions(input, new Dimensions(1,   3,  1, 15));
    testDimensions(input, new Dimensions(5,  30,  7,  7));
    testDimensions(input, new Dimensions(12, 12,  1, 17));
    testDimensions(input, new Dimensions(1,  30,  7,  7));
  }

  @Test
  public void testDimensionsMinimumRowsEnforced() throws Exception {
    int[] dims = PDF417.determineDimensions(5, 30, 1, 10, 20, 8);
    assertTrue(dims[1] >= 3);
    assertTrue(dims[0] * dims[1] >= 29);
  }

  @Test
  public void testInvalidDimensionsRejected() {
    int[][] invalid = {
        {5, 3, 3, 90},    // minCols > maxCols
        {5, 30, 1, 2},    // maxRows < 3
        {1, 30, 10, 5},   // minRows > maxRows
        {31, 40, 3, 90},  // minCols beyond 30
        {1, 30, 91, 100}, // minRows beyond 90
        {1, 30, -5, -1},  // negative rows
        {-5, -1, 3, 90},  // negative cols
    };
    for (int[] d : invalid) {
      try {
        PDF417.determineDimensions(d[0], d[1], d[2], d[3], 20, 8);
        fail("Expected WriterException for dimensions " + java.util.Arrays.toString(d));
      } catch (WriterException expected) {
        // expected
      }
    }
  }

  @Test
  public void testNonPositiveMinimumsClamped() throws Exception {
    int[] dims = PDF417.determineDimensions(0, 30, 0, 90, 20, 8);
    assertTrue(dims[0] >= 1);
    assertTrue(dims[1] >= 3);
  }

  @Test
  public void testMaxCodewordsAndOversizedDimensionsRejected() throws Exception {
    // Caller-supplied dimensions exceeding 928 codewords must throw WriterException (not AIOOBE)
    try {
      generatePDF417BitMatrix("A", 371, null, new Dimensions(30, 30, 32, 32));
      fail("Expected WriterException for cols * rows > 928");
    } catch (WriterException expected) {
      // expected
    }

    // 929 total codewords (source + EC + SLD = 929 > 928) must be rejected
    PDF417 pdf417 = new PDF417();
    pdf417.setDimensions(30, 1, 90, 3);
    pdf417.setCompaction(Compaction.BYTE);
    // 1 latch + 925 single-byte/base-900 codewords: 1110 bytes -> 1 + (1110/6)*5 = 926 source codewords
    // + 2 EC (level 0) + 1 SLD = 929 total codewords
    StringBuilder tooBig = new StringBuilder(1110);
    for (int i = 0; i < 1110; i++) {
      tooBig.append('A');
    }
    try {
      pdf417.generateBarcodeLogic(tooBig.toString(), 0);
      fail("Expected WriterException for 929 total codewords");
    } catch (WriterException expected) {
      // expected
    }

    // determineDimensions must skip candidates with cols * rows > 928 and select a valid <= 928 fit
    int[] dims = PDF417.determineDimensions(1, 20, 3, 90, 920, 4);
    assertTrue(dims[0] * dims[1] <= 928);
    assertTrue(dims[0] * dims[1] >= 925);
  }

  @Test
  public void testMaxInputLength() throws Exception {
    PDF417 pdf417 = new PDF417();
    pdf417.setDimensions(30, 1, 90, 3);

    // Maximum valid numeric payload at EC level 0 (2710 digits) still encodes
    StringBuilder maxDigits = new StringBuilder(2710);
    for (int i = 0; i < 2710; i++) {
      maxDigits.append('9');
    }
    pdf417.generateBarcodeLogic(maxDigits.toString(), 0, false);

    // Oversized input exceeding 3 * (927 - ecWords) must be rejected before high-level encoding
    StringBuilder tooBig = new StringBuilder(3000);
    for (int i = 0; i < 3000; i++) {
      tooBig.append((i & 1) == 0 ? 'A' : '\u03E8');
    }
    try {
      pdf417.generateBarcodeLogic(tooBig.toString(), 2, true);
      fail("Expected WriterException for oversized input");
    } catch (WriterException expected) {
      // expected
    }
  }

  public static void testDimensions(String input, Dimensions dimensions) throws Exception {
    int sourceCodeWords = 20;
    int errorCorrectionCodeWords = 8;
    
    int[] calculated = PDF417.determineDimensions(dimensions.getMinCols(), dimensions.getMaxCols(), 
          dimensions.getMinRows(), dimensions.getMaxRows(),
          sourceCodeWords, errorCorrectionCodeWords);
    
    assertNotNull(calculated);
    assertEquals(2,calculated.length);
    assertTrue(dimensions.getMinCols() <= calculated[0]);
    assertTrue(dimensions.getMaxCols() >= calculated[0]);
    assertTrue(dimensions.getMinRows() <= calculated[1]);
    assertTrue(dimensions.getMaxRows() >= calculated[1]);
    assertTrue(calculated[1] >= 3);
    assertTrue(calculated[0] * calculated[1] >= sourceCodeWords + 1 + errorCorrectionCodeWords);
    assertNotNull(generatePDF417BitMatrix(input, 371, null, dimensions));
  }

  public static BitMatrix generatePDF417BitMatrix(final String barcodeText, final int width, 
        final Integer heightRequested, final Dimensions dimensions) throws WriterException {
    final Writer barcodeWriter = new PDF417Writer();
    final int height = heightRequested == null ? width / 4 : heightRequested;
    Map<EncodeHintType, Object> hints = new HashMap<>();
    hints.put(EncodeHintType.MARGIN, 0);
    hints.put(EncodeHintType.PDF417_DIMENSIONS, dimensions);
    return barcodeWriter.encode(barcodeText, BarcodeFormat.PDF_417, width, height, hints);
  }
}
