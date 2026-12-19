/*
 * Copyright 2011 ZXing authors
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

package com.google.zxing.oned;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.Result;
import com.google.zxing.ResultPoint;
import com.google.zxing.common.BitArray;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.BitMatrixTestCase;
import org.junit.Assert;
import org.junit.Test;

/**
 * @author dsbnatut@gmail.com (Kazuki Nishiura)
 * @author Sean Owen
 */
public final class CodaBarWriterTestCase extends Assert {

  @Test
  public void testEncode() {
    doTest("B515-3/B",
           "00000" +
           "1001001011" + "0110101001" + "0101011001" + "0110101001" + "0101001101" +
           "0110010101" + "01101101011" + "01001001011" +
           "00000");
  }

  @Test
  public void testEncode2() {
    doTest("T123T",
           "00000" +
           "1011001001" + "0101011001" + "0101001011" + "0110010101" + "01011001001" +
           "00000");
  }

  @Test
  public void testAltStartEnd() {
    assertEquals(encode("T123456789-$T"), encode("A123456789-$A"));
  }

  @Test
  public void testNonAsciiDigits() {
    // Digits of other scripts have no Codabar encoding
    for (String contents : new String[] {"A\u0661\u0662\u0663A", "\u0661\u0662\u0663", "12\uFF1345", "A1\u09E7B"}) {
      try {
        encode(contents);
        fail("Expected IllegalArgumentException for " + contents);
      } catch (IllegalArgumentException iae) {
        assertTrue(iae.getMessage(), iae.getMessage().startsWith("Cannot encode"));
      }
    }
  }

  @Test
  public void testResultPointsWithLeadingBlackPixels() throws Exception {
    BitMatrix matrix = encode("A1234A");
    int width = matrix.getWidth();
    int leadingBlack = 15;
    BitArray row = new BitArray(leadingBlack + width);
    for (int x = 0; x < leadingBlack; x++) {
      row.set(x);
    }
    int firstBarX = -1;
    int lastBarEndX = -1;
    for (int x = 0; x < width; x++) {
      if (matrix.get(x, 0)) {
        row.set(leadingBlack + x);
        if (firstBarX < 0) {
          firstBarX = leadingBlack + x;
        }
        lastBarEndX = leadingBlack + x + 1;
      }
    }
    Result result = new CodaBarReader().decodeRow(0, row, null);
    assertEquals("1234", result.getText());
    ResultPoint[] points = result.getResultPoints();
    assertEquals(firstBarX, points[0].getX(), 0.0f);
    assertEquals(lastBarEndX, points[1].getX(), 0.0f);
  }

  private static void doTest(String input, CharSequence expected) {
    BitMatrix result = encode(input);
    assertEquals(expected, BitMatrixTestCase.matrixToString(result));
  }

  private static BitMatrix encode(String input) {
    return new CodaBarWriter().encode(input, BarcodeFormat.CODABAR, 0, 0);
  }

}
