/*
 * Copyright (C) 2012 ZXing authors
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

/*
 * These authors would like to acknowledge the Spanish Ministry of Industry,
 * Tourism and Trade, for the support in the project TSI020301-2008-2
 * "PIRAmIDE: Personalizable Interactions with Resources on AmI-enabled
 * Mobile Dynamic Environments", led by Treelogic
 * ( http://www.treelogic.com/ ):
 *
 *   http://www.piramidepse.com/
 */

package com.google.zxing.oned.rss.expanded;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.google.zxing.oned.OneDReader;
import com.google.zxing.oned.rss.DataCharacter;
import com.google.zxing.oned.rss.FinderPattern;
import com.google.zxing.oned.rss.RSSUtils;
import org.junit.Assert;
import org.junit.Test;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.NotFoundException;
import com.google.zxing.Result;
import com.google.zxing.common.BitArray;

/**
 * Tests {@link RSSExpandedReader} handling of stacked RSS barcodes.
 */
public final class RSSExpandedStackedInternalTestCase extends Assert {

  @Test
  public void testDecodingRowByRow() throws Exception {
    RSSExpandedReader rssExpandedReader = new RSSExpandedReader();

    BinaryBitmap binaryMap = TestCaseUtil.getBinaryBitmap("src/test/resources/blackbox/rssexpandedstacked-2/1000.png");

    int firstRowNumber = binaryMap.getHeight() / 3;
    BitArray firstRow = binaryMap.getBlackRow(firstRowNumber, null);
    try {
      rssExpandedReader.decodeRow2pairs(firstRowNumber, firstRow);
      fail(NotFoundException.class.getName() + " expected");
    } catch (NotFoundException nfe) {
      // ok
    }

    assertEquals(1, rssExpandedReader.getRows().size());
    ExpandedRow firstExpandedRow = rssExpandedReader.getRows().get(0);
    assertEquals(firstRowNumber, firstExpandedRow.getRowNumber());

    assertEquals(2, firstExpandedRow.getPairs().size());

    firstExpandedRow.getPairs().get(1).getFinderPattern().getStartEnd()[1] = 0;

    int secondRowNumber = 2 * binaryMap.getHeight() / 3;
    BitArray secondRow = binaryMap.getBlackRow(secondRowNumber, null);
    secondRow.reverse();

    List<ExpandedPair> totalPairs = rssExpandedReader.decodeRow2pairs(secondRowNumber, secondRow);

    Result result = RSSExpandedReader.constructResult(totalPairs);
    assertEquals("(01)98898765432106(3202)012345(15)991231", result.getText());
  }

  @Test
  public void testCompleteDecode() throws Exception {
    OneDReader rssExpandedReader = new RSSExpandedReader();

    BinaryBitmap binaryMap = TestCaseUtil.getBinaryBitmap("src/test/resources/blackbox/rssexpandedstacked-2/1000.png");

    Result result = rssExpandedReader.decode(binaryMap);
    assertEquals("(01)98898765432106(3202)012345(15)991231", result.getText());
  }

  @Test
  public void testUnchangedRowsSkipCheckRows() throws Exception {
    BinaryBitmap binaryMap = TestCaseUtil.getBinaryBitmap("src/test/resources/blackbox/rssexpandedstacked-2/1000.png");
    int firstRowNumber = binaryMap.getHeight() / 3;
    BitArray firstRow = binaryMap.getBlackRow(firstRowNumber, null);
    int secondRowNumber = 2 * binaryMap.getHeight() / 3;
    BitArray secondRow = binaryMap.getBlackRow(secondRowNumber, null);
    secondRow.reverse();

    // Decode row 2 in isolation so we can place it directly into the reader's row list
    RSSExpandedReader helper = new RSSExpandedReader();
    try {
      helper.decodeRow2pairs(secondRowNumber, secondRow);
      fail(NotFoundException.class.getName() + " expected");
    } catch (NotFoundException nfe) {
      // ok
    }
    ExpandedRow secondExpandedRow = helper.getRows().get(0);

    RSSExpandedReader reader = new RSSExpandedReader();
    try {
      reader.decodeRow2pairs(firstRowNumber, firstRow);
      fail(NotFoundException.class.getName() + " expected");
    } catch (NotFoundException nfe) {
      // ok
    }
    reader.getRows().add(secondExpandedRow);

    // Re-decoding a duplicate row does not modify rows, so checkRows() should not re-run
    try {
      reader.decodeRow2pairs(firstRowNumber, firstRow);
      fail(NotFoundException.class.getName() + " expected");
    } catch (NotFoundException nfe) {
      // ok
    }

    // Confirm the stored rows themselves form a valid stacked symbol
    List<ExpandedPair> pairs = reader.checkRows(false);
    assertNotNull(pairs);
    assertEquals("(01)98898765432106(3202)012345(15)991231", RSSExpandedReader.constructResult(pairs).getText());
  }

  @Test
  public void testCheckRowsStepBudgetCapsBacktracking() {
    // Craft 25 single-pair rows matching {A, A, B, B, C, D, D, E, E, F, F} with alternating parity.
    // Counts per position: 3*3*3*3*2*2*2*2*2*2*1 = 5,184 leaf combinations, exceeding the step budget.
    int[] sequence = {0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5};
    int[] copies = {3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 1};

    RSSExpandedReader reader = new RSSExpandedReader();
    int rowNum = 0;
    for (int pos = 0; pos < sequence.length; pos++) {
      boolean startFromEven = (pos % 2) != 0;
      for (int c = 0; c < copies[pos]; c++) {
        // Only the very last combination has a valid check character (211 * (22 - 4) + 0 = 3798)
        int leftVal = (pos == 0 && c == copies[pos] - 1) ? 211 * (22 - 4) : 100 + rowNum;
        ExpandedPair pair = makePair(sequence[pos], leftVal, 0, 1 + rowNum, 0, rowNum);
        reader.getRows().add(new ExpandedRow(Collections.singletonList(pair), rowNum, startFromEven));
        rowNum++;
      }
    }
    assertEquals(25, reader.getRows().size());

    // Step cap stops backtracking before reaching the final valid combination
    assertNull(reader.checkRows(false));
  }

  @Test
  public void testRejectInteriorMustBeLastAndAllowFinalMustBeLast() {
    // Interior pair with rightChar == null (mustBeLast) must be rejected even if checksum matches for s = 5
    int validCheckFor5 = 211 * (5 - 4) + 10;
    ExpandedPair p0 = makePair(0, validCheckFor5, 0, 1, 2, 0);
    ExpandedPair p1NullRight = new ExpandedPair(new DataCharacter(2, 3), null, makeFinder(1, 0));
    ExpandedPair p2 = makePair(1, 3, 4, 4, 1, 1);

    // Case 1: row 0 ends in mustBeLast(), followed by row 1
    RSSExpandedReader reader = new RSSExpandedReader();
    reader.getRows().add(new ExpandedRow(Arrays.asList(p0, p1NullRight), 0, false));
    reader.getRows().add(new ExpandedRow(Collections.singletonList(p2), 1, false));
    assertNull(reader.checkRows(false));

    // Case 2: interior rightChar == null within a single row (tests checkChecksum guard directly)
    reader.reset();
    reader.getRows().add(new ExpandedRow(Arrays.asList(p0, p1NullRight, p2), 0, false));
    assertNull(reader.checkRows(false));

    // Case 3: final pair with rightChar == null is valid (odd total character count, s = 5)
    ExpandedPair p1Full = makePair(1, 2, 3, 3, 4, 0);
    ExpandedPair p2NullRight = new ExpandedPair(new DataCharacter(4, 1), null, makeFinder(1, 1));
    reader.reset();
    reader.getRows().add(new ExpandedRow(Arrays.asList(p0, p1Full), 0, false));
    reader.getRows().add(new ExpandedRow(Collections.singletonList(p2NullRight), 1, false));
    List<ExpandedPair> pairs = reader.checkRows(false);
    assertNotNull(pairs);
    assertEquals(3, pairs.size());
    assertEquals(12 * 4, BitArrayBuilder.buildBitArray(pairs).getSize());
  }

  @Test
  public void testRejectStartFromEvenSingleRow() throws Exception {
    // Construct a row starting with even finder pattern A2 followed by odd finder pattern A1 ({A, A})
    // whose check character matches checkChecksum() when decoded with startFromEven == true.
    int[] c1Widths = {1, 1, 1, 1, 1, 3, 1, 8}; // oddSum=4, evenSum=13
    int[] c2Widths = {1, 1, 1, 1, 1, 3, 1, 8};
    int[] c3Widths = {1, 1, 1, 1, 1, 3, 1, 8};

    // Weight rows from ISO/IEC 24724: A2 right = row 2, A1 left = unweighted (A1 left), A1 right = row 0
    int[] wRow0 = {  1,   3,   9,  27,  81,  32,  96,  77};
    int[] wRow2 = {189, 145,  13,  39, 117, 140, 209, 205};
    // Right data chars are reversed in decodeDataCharacter(), so apply weights to the unreversed widths
    int checksum = (weightedSum(c1Widths, wRow2) + weightedSum(c3Widths, wRow0)) % 211;
    int[] c0Widths = findWidthsForValue(checksum);

    // Build BitArray (2 pixels per module):
    // guard | C0 (left of A2) | A2 (even) | C1 (right of A2) | C2 (left of A1) | A1 (odd) | C3 (right of A1) | guard
    BitArray row = new BitArray();
    appendRuns(row, false, 4, 1, 1); // quiet zone + guard (ends white before C0's leading black bar)
    appendRuns(row, true, c0Widths); // left of A2: ends white before A2's leading black bar
    appendRuns(row, true, 1, 1, 4, 8, 1); // A2 (even): black, white, black, white, black
    appendRuns(row, false, reverse(c1Widths)); // right of A2: starts white, ends black
    appendRuns(row, false, c2Widths); // left of A1: starts white, ends black before A1's leading white space
    appendRuns(row, false, 1, 8, 4, 1, 1); // A1 (odd): white, black, white, black, white
    appendRuns(row, true, reverse(c3Widths)); // right of A1: starts black, ends white
    appendRuns(row, true, 1, 4); // guard bar + quiet zone

    RSSExpandedReader reader = new RSSExpandedReader();
    try {
      reader.decodeRow(0, row, null);
      fail(NotFoundException.class.getName() + " expected");
    } catch (NotFoundException nfe) {
      // ok
    }

    // Verify the even-started row was actually decoded with valid checksum, yet rejected as a standalone symbol
    assertEquals(1, reader.getRows().size());
    ExpandedRow stored = reader.getRows().get(0);
    assertTrue(stored.isStartFromEven());
    assertEquals(2, stored.getPairs().size());
    ExpandedPair firstPair = stored.getPairs().get(0);
    ExpandedPair secondPair = stored.getPairs().get(1);
    assertEquals(0, firstPair.getFinderPattern().getValue());
    assertEquals(0, secondPair.getFinderPattern().getValue());
    int decodedChecksum = (firstPair.getRightChar().getChecksumPortion() +
        secondPair.getLeftChar().getChecksumPortion() +
        secondPair.getRightChar().getChecksumPortion()) % 211;
    assertEquals(decodedChecksum, firstPair.getLeftChar().getValue());

    // Even with a second row present, checkRows() must not return an even-started row as a complete symbol
    reader.getRows().add(new ExpandedRow(Collections.singletonList(makePair(2, 0, 0, 0, 0, 1)), 1, false));
    assertNull(reader.checkRows(false));
    assertNull(reader.checkRows(true));
  }

  private static ExpandedPair makePair(int finderValue,
                                       int leftValue,
                                       int leftChecksum,
                                       int rightValue,
                                       int rightChecksum,
                                       int rowNumber) {
    return new ExpandedPair(
        new DataCharacter(leftValue, leftChecksum),
        new DataCharacter(rightValue, rightChecksum),
        makeFinder(finderValue, rowNumber));
  }

  private static FinderPattern makeFinder(int value, int rowNumber) {
    return new FinderPattern(value, new int[] {0, 15}, 0, 15, rowNumber);
  }

  private static int weightedSum(int[] widths, int[] weights) {
    int sum = 0;
    for (int i = 0; i < widths.length; i++) {
      sum += widths[i] * weights[i];
    }
    return sum;
  }

  private static int[] findWidthsForValue(int targetValue) {
    // Group 0: oddSum = 12 (oddWidest = 7), evenSum = 5 (evenWidest = 2), tEven = 4, gSum = 0 -> covers [0, 347]
    int[][] evenCandidates = {{2, 1, 1, 1}, {1, 2, 1, 1}, {1, 1, 2, 1}, {1, 1, 1, 2}};
    for (int o0 = 1; o0 <= 7; o0++) {
      for (int o1 = 1; o1 <= 7; o1++) {
        for (int o2 = 1; o2 <= 7; o2++) {
          int o3 = 12 - o0 - o1 - o2;
          if (o3 < 1 || o3 > 7) {
            continue;
          }
          int[] odd = {o0, o1, o2, o3};
          int vOdd = RSSUtils.getRSSvalue(odd, 7, true);
          for (int[] even : evenCandidates) {
            int vEven = RSSUtils.getRSSvalue(even, 2, false);
            if (vOdd * 4 + vEven == targetValue) {
              return new int[] {o0, even[0], o1, even[1], o2, even[2], o3, even[3]};
            }
          }
        }
      }
    }
    throw new IllegalArgumentException("No widths found for " + targetValue);
  }

  private static int[] reverse(int[] widths) {
    int[] reversed = new int[widths.length];
    for (int i = 0; i < widths.length; i++) {
      reversed[i] = widths[widths.length - 1 - i];
    }
    return reversed;
  }

  private static void appendRuns(BitArray row, boolean startBlack, int... widths) {
    boolean black = startBlack;
    for (int w : widths) {
      for (int i = 0; i < w * 2; i++) {
        row.appendBit(black);
      }
      black = !black;
    }
  }

}
