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

package com.google.zxing.oned.rss;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.NotFoundException;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitArray;
import com.google.zxing.common.GlobalHistogramBinarizer;
import org.junit.Assert;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Tests {@link RSS14Reader}.
 */
public final class RSS14ReaderTestCase extends Assert {

  private static final int[] OUTSIDE_EVEN_TOTAL_SUBSET = {1, 10, 34, 70, 126};
  private static final int[] INSIDE_ODD_TOTAL_SUBSET = {4, 20, 48, 81};
  private static final int[] OUTSIDE_GSUM = {0, 161, 961, 2015, 2715};
  private static final int[] INSIDE_GSUM = {0, 336, 1036, 1516};
  private static final int[] OUTSIDE_ODD_WIDEST = {8, 6, 4, 3, 1};
  private static final int[] INSIDE_ODD_WIDEST = {2, 4, 6, 8};

  private static final int[][] FINDER_PATTERNS = {
      {3, 8, 2, 1},
      {3, 5, 5, 1},
      {3, 3, 7, 1},
      {3, 1, 9, 1},
      {2, 7, 4, 1},
      {2, 5, 6, 1},
      {2, 3, 8, 1},
      {1, 5, 7, 1},
      {1, 3, 9, 1},
  };

  @Test
  public void testDecodeCompositeLinkageFlag() throws Exception {
    assertDecoded("00012345678905", encodeRSS14Row(1234567890L));
    assertDecoded("00012345678905", encodeRSS14Row(10_000_000_000_000L + 1234567890L));
    assertDecoded("00000000000000", encodeRSS14Row(10_000_000_000_000L));
    assertDecoded("99999999999997", encodeRSS14Row(19_999_999_999_999L));
  }

  @Test
  public void testRejectIllegalSymbolValueAndSkipInvalidCandidate() throws Exception {
    RSS14Reader reader = new RSS14Reader();
    BitArray illegalRow = encodeRSS14Row(20_000_000_000_000L);
    for (int row = 0; row < 3; row++) {
      try {
        reader.decodeRow(row, illegalRow, null);
        fail("Expected NotFoundException for symbolValue >= 20_000_000_000_000");
      } catch (NotFoundException expected) {
        // expected
      }
    }

    // Reusing the same reader with the invalid pair still tallied must skip it and decode the valid pair.
    BitArray validRow = encodeRSS14Row(1234567890L);
    Result result = null;
    for (int row = 3; row < 6; row++) {
      try {
        result = reader.decodeRow(row, validRow, null);
        break;
      } catch (NotFoundException ignored) {
        // wait until count > 1
      }
    }
    assertNotNull(result);
    assertEquals(BarcodeFormat.RSS_14, result.getBarcodeFormat());
    assertEquals("00012345678905", result.getText());
  }

  @Test
  public void testRejectForbiddenFinderPairs() throws Exception {
    long check8Value = findSymbolValueWithCheckValue(8);
    assertDecoded(formatGTIN14(check8Value), encodeRSS14Row(check8Value, 1, 0));
    assertRejected(encodeRSS14Row(check8Value, 0, 8));

    long check71Value = findSymbolValueWithCheckValue(71);
    assertDecoded(formatGTIN14(check71Value), encodeRSS14Row(check71Value, 8, 1));
    assertRejected(encodeRSS14Row(check71Value, 8, 0));
  }

  @Test
  public void testRejectInvalidElementCounts() {
    EncodedChar validOut = encodeCharacter(100, true);
    EncodedChar validIn = encodeCharacter(100, false);

    // Inside character group 3 with oddCounts[0] == 5 (> 4) would produce vOdd == 81 and overflow into outside char
    EncodedChar badInsideOdd0 = buildEncodedChar(new int[] {5, 1, 1, 4}, new int[] {1, 1, 1, 1});
    assertRejected(encodeRSS14Row(validOut, badInsideOdd0, validOut, validIn));

    // Outside character group 2 with evenCounts = {2, 2, 2, 2} violates noNarrow (no width-1 element)
    EncodedChar badOutsideNoNarrow = buildEncodedChar(new int[] {1, 1, 2, 4}, new int[] {2, 2, 2, 2});
    assertRejected(encodeRSS14Row(badOutsideNoNarrow, validIn, validOut, validIn));

    // Outside character group 1 (oddSum == 10, oddWidest == 6) with oddCounts[0] == 7 exceeds widest
    EncodedChar badOutsideWidest = buildEncodedChar(new int[] {7, 1, 1, 1}, new int[] {1, 1, 2, 2});
    assertRejected(encodeRSS14Row(badOutsideWidest, validIn, validOut, validIn));
  }

  @Test
  public void testRotatedRetryDoesNotLeakUnrotatedPairs() throws Exception {
    BitArray fullRow = encodeRSS14Row(1234567890L);
    int moduleWidth = 2;
    int quietZone = 10 * moduleWidth;
    // Left half: 1B guard + 16 (C1) + 15 (left finder) + 15 (C2) = 47 modules.
    int split = quietZone + 47 * moduleWidth;
    // Include one black module after C2's trailing space so C2's final run is bounded.
    int leftEnd = split + moduleWidth;

    int size = fullRow.getSize() + 40;
    int[] pixels = new int[size * size];
    Arrays.fill(pixels, 0xFFFFFFFF);

    // Place only the left half horizontally in the top rows.
    for (int y = 10; y < 30; y++) {
      for (int x = 0; x < leftEnd; x++) {
        if (fullRow.get(x)) {
          pixels[y * size + x] = 0xFF000000;
        }
      }
    }

    // Place only the right half vertically near the right edge so it appears horizontally
    // after the 90-degree CCW TRY_HARDER rotation.
    for (int x = size - 30; x < size - 10; x++) {
      for (int y = split; y < fullRow.getSize(); y++) {
        if (fullRow.get(y)) {
          pixels[y * size + x] = 0xFF000000;
        }
      }
    }

    BinaryBitmap bitmap = new BinaryBitmap(
        new GlobalHistogramBinarizer(new RGBLuminanceSource(size, size, pixels)));
    Map<DecodeHintType,?> hints = Collections.singletonMap(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    try {
      new RSS14Reader().decode(bitmap, hints);
      fail("Expected NotFoundException when left and right halves have different orientations");
    } catch (NotFoundException expected) {
      // expected
    }
  }

  private static void assertDecoded(String expectedText, BitArray row) throws Exception {
    RSS14Reader reader = new RSS14Reader();
    Result result = null;
    for (int i = 0; i < 3; i++) {
      try {
        result = reader.decodeRow(i, row, null);
        break;
      } catch (NotFoundException ignored) {
        // tally pair across rows until count > 1
      }
    }
    assertNotNull("Expected RSS-14 decode for " + expectedText, result);
    assertEquals(BarcodeFormat.RSS_14, result.getBarcodeFormat());
    assertEquals(expectedText, result.getText());
  }

  private static void assertRejected(BitArray row) {
    RSS14Reader reader = new RSS14Reader();
    for (int i = 0; i < 3; i++) {
      try {
        reader.decodeRow(i, row, null);
        fail("Expected NotFoundException");
      } catch (NotFoundException expected) {
        // expected
      }
    }
  }

  private static long findSymbolValueWithCheckValue(int targetCheckValue) {
    for (long value = 100_000_000_000L; value < 100_000_010_000L; value++) {
      if (computeCheckValue(value) == targetCheckValue) {
        return value;
      }
    }
    throw new IllegalStateException("No symbol value found for check value " + targetCheckValue);
  }

  private static int computeCheckValue(long symbolValue) {
    int leftPair = (int) (symbolValue / 4537077L);
    int rightPair = (int) (symbolValue % 4537077L);
    EncodedChar leftOut = encodeCharacter(leftPair / 1597, true);
    EncodedChar leftIn = encodeCharacter(leftPair % 1597, false);
    EncodedChar rightOut = encodeCharacter(rightPair / 1597, true);
    EncodedChar rightIn = encodeCharacter(rightPair % 1597, false);
    int leftCheck = leftOut.checksumPortion + 4 * leftIn.checksumPortion;
    int rightCheck = rightOut.checksumPortion + 4 * rightIn.checksumPortion;
    return (leftCheck + 16 * rightCheck) % 79;
  }

  private static String formatGTIN14(long dataValue) {
    String raw = String.valueOf(dataValue);
    StringBuilder sb = new StringBuilder(14);
    for (int i = 13 - raw.length(); i > 0; i--) {
      sb.append('0');
    }
    sb.append(raw);
    int sum = 0;
    for (int i = 0; i < 13; i++) {
      int digit = sb.charAt(i) - '0';
      sum += (i & 0x01) == 0 ? 3 * digit : digit;
    }
    sb.append((10 - (sum % 10)) % 10);
    return sb.toString();
  }

  private static BitArray encodeRSS14Row(long symbolValue) {
    int leftPair = (int) (symbolValue / 4537077L);
    int rightPair = (int) (symbolValue % 4537077L);
    return encodeRSS14Row(
        encodeCharacter(leftPair / 1597, true),
        encodeCharacter(leftPair % 1597, false),
        encodeCharacter(rightPair / 1597, true),
        encodeCharacter(rightPair % 1597, false));
  }

  private static BitArray encodeRSS14Row(long symbolValue, int leftFinder, int rightFinder) {
    int leftPair = (int) (symbolValue / 4537077L);
    int rightPair = (int) (symbolValue % 4537077L);
    EncodedChar c1 = encodeCharacter(leftPair / 1597, true);
    EncodedChar c2 = encodeCharacter(leftPair % 1597, false);
    EncodedChar c3 = encodeCharacter(rightPair / 1597, true);
    EncodedChar c4 = encodeCharacter(rightPair % 1597, false);
    return encodeRSS14Row(c1, c2, c3, c4, leftFinder, rightFinder);
  }

  private static BitArray encodeRSS14Row(EncodedChar c1, EncodedChar c2, EncodedChar c3, EncodedChar c4) {
    int leftCheck = c1.checksumPortion + 4 * c2.checksumPortion;
    int rightCheck = c3.checksumPortion + 4 * c4.checksumPortion;
    int finderIndex = (leftCheck + 16 * rightCheck) % 79;
    if (finderIndex >= 8) {
      finderIndex++;
    }
    if (finderIndex >= 72) {
      finderIndex++;
    }
    return encodeRSS14Row(c1, c2, c3, c4, finderIndex / 9, finderIndex % 9);
  }

  private static BitArray encodeRSS14Row(EncodedChar c1,
                                         EncodedChar c2,
                                         EncodedChar c3,
                                         EncodedChar c4,
                                         int leftFinder,
                                         int rightFinder) {

    // Elements alternate starting with a white quiet zone, then left guard bar (1B):
    // Left guard: 1B
    // C1 (left outside): S0, B0, S1, B1, S2, B2, S3, B3
    // Left finder: S(p0), B(p1), S(p2), B(p3), S(1)
    // C2 (left inside): B(e3), S(o3), B(e2), S(o2), B(e1), S(o1), B(e0), S(o0)
    // C4 (right inside): B(o0), S(e0), B(o1), S(e1), B(o2), S(e2), B(o3), S(e3)
    // Right finder: B(1), S(p3), B(p2), S(p1), B(p0)
    // C3 (right outside): S3, B3, S2, B2, S1, B1, S0, B0
    // Right guard: 1S, 1B
    List<Integer> runs = new ArrayList<>();
    runs.add(1); // left guard bar
    for (int i = 0; i < 4; i++) {
      runs.add(c1.odd[i]);
      runs.add(c1.even[i]);
    }
    int[] leftFinderPattern = FINDER_PATTERNS[leftFinder];
    for (int w : leftFinderPattern) {
      runs.add(w);
    }
    runs.add(1);
    for (int i = 3; i >= 0; i--) {
      runs.add(c2.even[i]);
      runs.add(c2.odd[i]);
    }
    for (int i = 0; i < 4; i++) {
      runs.add(c4.odd[i]);
      runs.add(c4.even[i]);
    }
    int[] rightFinderPattern = FINDER_PATTERNS[rightFinder];
    runs.add(1);
    for (int i = 3; i >= 0; i--) {
      runs.add(rightFinderPattern[i]);
    }
    for (int i = 3; i >= 0; i--) {
      runs.add(c3.even[i]);
      runs.add(c3.odd[i]);
    }
    runs.add(1); // right guard space
    runs.add(1); // right guard bar

    int moduleWidth = 2;
    int quietZone = 10 * moduleWidth;
    int totalWidth = quietZone * 2;
    for (int r : runs) {
      totalWidth += r * moduleWidth;
    }
    BitArray row = new BitArray(totalWidth);
    int pos = quietZone;
    boolean black = true;
    for (int r : runs) {
      int width = r * moduleWidth;
      if (black) {
        row.setRange(pos, pos + width);
      }
      pos += width;
      black = !black;
    }
    return row;
  }

  private static EncodedChar encodeCharacter(int charValue, boolean outside) {
    int[] odd;
    int[] even;
    if (outside) {
      int group = OUTSIDE_GSUM.length - 1;
      while (OUTSIDE_GSUM[group] > charValue) {
        group--;
      }
      int v = charValue - OUTSIDE_GSUM[group];
      int tEven = OUTSIDE_EVEN_TOTAL_SUBSET[group];
      int oddSum = 12 - 2 * group;
      int oddWidest = OUTSIDE_ODD_WIDEST[group];
      odd = findWidths(v / tEven, oddSum, oddWidest, false);
      even = findWidths(v % tEven, 16 - oddSum, 9 - oddWidest, true);
    } else {
      int group = INSIDE_GSUM.length - 1;
      while (INSIDE_GSUM[group] > charValue) {
        group--;
      }
      int v = charValue - INSIDE_GSUM[group];
      int tOdd = INSIDE_ODD_TOTAL_SUBSET[group];
      int evenSum = 10 - 2 * group;
      int oddWidest = INSIDE_ODD_WIDEST[group];
      even = findWidths(v / tOdd, evenSum, 9 - oddWidest, false);
      odd = findWidths(v % tOdd, 15 - evenSum, oddWidest, true);
    }
    return buildEncodedChar(odd, even);
  }

  private static EncodedChar buildEncodedChar(int[] odd, int[] even) {
    int oddChecksum = 0;
    int evenChecksum = 0;
    for (int i = 3; i >= 0; i--) {
      oddChecksum = oddChecksum * 9 + odd[i];
      evenChecksum = evenChecksum * 9 + even[i];
    }
    return new EncodedChar(odd, even, oddChecksum + 3 * evenChecksum);
  }

  private static int[] findWidths(int targetValue, int sum, int maxWidth, boolean noNarrow) {
    int[] widths = new int[4];
    for (int w0 = 1; w0 <= maxWidth; w0++) {
      widths[0] = w0;
      for (int w1 = 1; w1 <= maxWidth; w1++) {
        widths[1] = w1;
        for (int w2 = 1; w2 <= maxWidth; w2++) {
          int w3 = sum - w0 - w1 - w2;
          if (w3 < 1 || w3 > maxWidth) {
            continue;
          }
          if (noNarrow && w0 != 1 && w1 != 1 && w2 != 1 && w3 != 1) {
            continue;
          }
          widths[2] = w2;
          widths[3] = w3;
          if (RSSUtils.getRSSvalue(widths, maxWidth, noNarrow) == targetValue) {
            return widths;
          }
        }
      }
    }
    throw new IllegalArgumentException("No widths for value " + targetValue);
  }

  private static final class EncodedChar {
    private final int[] odd;
    private final int[] even;
    private final int checksumPortion;

    private EncodedChar(int[] odd, int[] even, int checksumPortion) {
      this.odd = odd;
      this.even = even;
      this.checksumPortion = checksumPortion;
    }
  }

}
