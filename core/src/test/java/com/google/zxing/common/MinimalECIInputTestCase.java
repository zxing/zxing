/*
 * Copyright 2026 ZXing authors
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

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.EncodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.datamatrix.DataMatrixReader;
import com.google.zxing.datamatrix.DataMatrixWriter;
import com.google.zxing.pdf417.PDF417Reader;
import com.google.zxing.pdf417.PDF417Writer;
import org.junit.Assert;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Tests {@link MinimalECIInput}.
 */
public final class MinimalECIInputTestCase extends Assert {

  @Test
  public void testCharCode1000NotTreatedAsFNC1() throws Exception {
    // U+03E8 (decimal 1000) must not collide with the internal FNC1 sentinel value
    String payload = "A\u03E8B";
    MinimalECIInput input = new MinimalECIInput(payload, null, -1);
    for (int i = 0; i < input.length(); i++) {
      assertFalse("U+03E8 must not be treated as FNC1", input.isFNC1(i));
    }
    assertEquals(5, input.length()); // 'A', ECI(26), 0xCF, 0xA8, 'B'
    assertEquals('A', input.charAt(0));
    assertTrue(input.isECI(1));
    assertEquals(26, input.getECIValue(1));
    assertEquals(0xCF, input.charAt(2));
    assertEquals(0xA8, input.charAt(3));
    assertEquals('B', input.charAt(4));

    // Round-trip through Data Matrix compact mode (non-GS1 and GS1)
    Map<DecodeHintType,Object> pureHints = Collections.singletonMap(DecodeHintType.PURE_BARCODE, Boolean.TRUE);
    for (boolean gs1 : new boolean[] { false, true }) {
      Map<EncodeHintType,Object> dmHints = new EnumMap<>(EncodeHintType.class);
      dmHints.put(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
      if (gs1) {
        dmHints.put(EncodeHintType.GS1_FORMAT, Boolean.TRUE);
      }
      BitMatrix dm = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0, dmHints);
      Result decoded = new DataMatrixReader().decode(toBitmap(dm, 4, 4), pureHints);
      assertEquals(gs1 ? "\u001D" + payload : payload, decoded.getText());
    }

    // Round-trip through PDF417 with AUTO_ECI
    Map<EncodeHintType,Object> pdfHints = new EnumMap<>(EncodeHintType.class);
    pdfHints.put(EncodeHintType.PDF417_AUTO_ECI, Boolean.TRUE);
    pdfHints.put(EncodeHintType.MARGIN, 10);
    BitMatrix pdf = new PDF417Writer().encode(payload, BarcodeFormat.PDF_417, 200, 100, pdfHints);
    assertEquals(payload, new PDF417Reader().decode(toBitmap(pdf, 1, 0)).getText());
  }

  @Test
  public void testSurrogatePairAndEmptyStringWithUtfPriority() throws Exception {
    // Empty string with UTF-8 priority must not crash with StringIndexOutOfBoundsException
    MinimalECIInput empty = new MinimalECIInput("", StandardCharsets.UTF_8, -1);
    assertEquals(0, empty.length());

    // Supplementary Unicode code point (U+1F600 grinning face, surrogate pair \uD83D\uDE00)
    String payload = "hi\uD83D\uDE00!";
    MinimalECIInput input = new MinimalECIInput(payload, null, -1);
    assertTrue(input.length() > payload.length());

    // Round-trip through Data Matrix compact mode and PDF417 AUTO_ECI
    Map<DecodeHintType,Object> pureHints = Collections.singletonMap(DecodeHintType.PURE_BARCODE, Boolean.TRUE);
    Map<EncodeHintType,Object> dmHints = Collections.singletonMap(EncodeHintType.DATA_MATRIX_COMPACT, Boolean.TRUE);
    BitMatrix dm = new DataMatrixWriter().encode(payload, BarcodeFormat.DATA_MATRIX, 0, 0, dmHints);
    assertEquals(payload, new DataMatrixReader().decode(toBitmap(dm, 4, 4), pureHints).getText());

    Map<EncodeHintType,Object> pdfHints = new EnumMap<>(EncodeHintType.class);
    pdfHints.put(EncodeHintType.PDF417_AUTO_ECI, Boolean.TRUE);
    pdfHints.put(EncodeHintType.MARGIN, 10);
    BitMatrix pdf = new PDF417Writer().encode(payload, BarcodeFormat.PDF_417, 200, 100, pdfHints);
    assertEquals(payload, new PDF417Reader().decode(toBitmap(pdf, 1, 0)).getText());
  }

  @Test
  public void testLargeMultiCharsetOrderPreserved() {
    // Verify append + reverse preserves exact ECI, multi-byte, surrogate, and FNC1 ordering on large inputs
    String unit = "A\u03E8\uD83D\uDE00\u001DB";
    StringBuilder sb = new StringBuilder(unit.length() * 500);
    for (int i = 0; i < 500; i++) {
      sb.append(unit);
    }
    MinimalECIInput input = new MinimalECIInput(sb.toString(), StandardCharsets.UTF_8, 0x1D);
    // Leading UTF-8 ECI (26) followed by 500 repetitions of: 'A' (1), U+03E8 (2), U+1F600 (4), FNC1 (1), 'B' (1)
    assertEquals(1 + 500 * 9, input.length());
    assertTrue(input.isECI(0));
    assertEquals(26, input.getECIValue(0));
    for (int i = 0; i < 500; i++) {
      int base = 1 + i * 9;
      assertEquals('A', input.charAt(base));
      assertEquals(0xCF, input.charAt(base + 1));
      assertEquals(0xA8, input.charAt(base + 2));
      assertEquals(0xF0, input.charAt(base + 3));
      assertEquals(0x9F, input.charAt(base + 4));
      assertEquals(0x98, input.charAt(base + 5));
      assertEquals(0x80, input.charAt(base + 6));
      assertTrue(input.isFNC1(base + 7));
      assertEquals('B', input.charAt(base + 8));
    }
  }

  private static BinaryBitmap toBitmap(BitMatrix matrix, int scale, int pad) {
    int width = matrix.getWidth() * scale + 2 * pad;
    int height = matrix.getHeight() * scale + 2 * pad;
    int[] pixels = new int[width * height];
    Arrays.fill(pixels, 0xFFFFFFFF);
    for (int y = 0; y < matrix.getHeight(); y++) {
      for (int x = 0; x < matrix.getWidth(); x++) {
        if (matrix.get(x, y)) {
          for (int dy = 0; dy < scale; dy++) {
            for (int dx = 0; dx < scale; dx++) {
              pixels[(y * scale + dy + pad) * width + (x * scale + dx + pad)] = 0xFF000000;
            }
          }
        }
      }
    }
    return new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, height, pixels)));
  }

}
