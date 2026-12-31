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

package com.google.zxing.oned;

import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.common.BitArray;
import org.junit.Assert;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests {@link ITFReader}.
 */
public final class ITFReaderTestCase extends Assert {

  private static final int[][] DIGIT_PATTERNS = {
      {1, 1, 2, 2, 1}, // 0
      {2, 1, 1, 1, 2}, // 1
      {1, 2, 1, 1, 2}, // 2
      {2, 2, 1, 1, 1}, // 3
      {1, 1, 2, 1, 2}, // 4
      {2, 1, 2, 1, 1}, // 5
      {1, 2, 2, 1, 1}, // 6
      {1, 1, 1, 2, 2}, // 7
      {2, 1, 1, 2, 1}, // 8
      {1, 2, 1, 2, 1}, // 9
  };

  @Test
  public void testDecodeSameDigit2x3xTie() throws Exception {
    // Wide:narrow ratio 39:16 = 2.4375:1 is ISO/IEC 16390 compliant and yields identical
    // variance (12.0f / 126) against both the 2x and 3x templates of the same digit.
    BitArray row = buildITFRow("0123456789", 16, 39);
    Result result = new ITFReader().decodeRow(0, row, null);
    assertEquals("0123456789", result.getText());
  }

  @Test(expected = NotFoundException.class)
  public void testDecodeDistinctDigitTieRejected() throws Exception {
    int narrow = 10;
    int wide = 20;
    List<Integer> runs = new ArrayList<>();
    // Start pattern: N, N, N, N
    for (int i = 0; i < 4; i++) {
      runs.add(narrow);
    }
    // Two valid digit pairs ("1234")
    appendDigitPair(runs, 1, 2, narrow, wide);
    appendDigitPair(runs, 3, 4, narrow, wide);
    // Ambiguous digit pair: black {10, 10, 20, 15, 15} ties equally between digit 0 and digit 4
    int[] ambiguousBlack = {10, 10, 20, 15, 15};
    int[] validWhite = {10, 10, 20, 20, 10};
    for (int i = 0; i < 5; i++) {
      runs.add(ambiguousBlack[i]);
      runs.add(validWhite[i]);
    }
    // End pattern: W, N, N
    runs.add(wide);
    runs.add(narrow);
    runs.add(narrow);

    BitArray row = buildRowFromRuns(runs, narrow * 10);
    new ITFReader().decodeRow(0, row, null);
  }

  @Test(expected = NotFoundException.class)
  public void testDecodeMiddleRejectsOverrunIntoEndGuard() throws Exception {
    int narrow = 1;
    int wide = 3;
    List<Integer> runs = new ArrayList<>();
    // Start pattern: N, N, N, N
    for (int i = 0; i < 4; i++) {
      runs.add(narrow);
    }
    // Three valid digit pairs ("123456") = 30 runs
    appendDigitPair(runs, 1, 2, narrow, wide);
    appendDigitPair(runs, 3, 4, narrow, wide);
    appendDigitPair(runs, 5, 6, narrow, wide);
    // Damaged trailing pair with only 8 runs (first 4 bars of digit 1 and first 4 spaces of digit 0).
    // Combined with the end guard's leading {W, N}, this would fabricate a bogus "10" pair if overrun is allowed.
    int[] truncatedPair = {wide, narrow, narrow, narrow, narrow, wide, narrow, wide};
    for (int r : truncatedPair) {
      runs.add(r);
    }
    // End pattern: W, N, N
    runs.add(wide);
    runs.add(narrow);
    runs.add(narrow);

    BitArray row = buildRowFromRuns(runs, narrow * 10);
    new ITFReader().decodeRow(0, row, null);
  }

  private static BitArray buildITFRow(String digits, int narrow, int wide) {
    List<Integer> runs = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      runs.add(narrow);
    }
    for (int i = 0; i < digits.length(); i += 2) {
      appendDigitPair(runs, digits.charAt(i) - '0', digits.charAt(i + 1) - '0', narrow, wide);
    }
    runs.add(wide);
    runs.add(narrow);
    runs.add(narrow);
    return buildRowFromRuns(runs, narrow * 10);
  }

  private static void appendDigitPair(List<Integer> runs, int first, int second, int narrow, int wide) {
    int[] p1 = DIGIT_PATTERNS[first];
    int[] p2 = DIGIT_PATTERNS[second];
    for (int i = 0; i < 5; i++) {
      runs.add(p1[i] == 2 ? wide : narrow);
      runs.add(p2[i] == 2 ? wide : narrow);
    }
  }

  private static BitArray buildRowFromRuns(List<Integer> runs, int quietZone) {
    int totalWidth = quietZone * 2;
    for (int r : runs) {
      totalWidth += r;
    }
    BitArray row = new BitArray(totalWidth);
    int pos = quietZone;
    boolean black = true;
    for (int r : runs) {
      if (black) {
        row.setRange(pos, pos + r);
      }
      pos += r;
      black = !black;
    }
    return row;
  }

}
