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

    RSSExpandedReader reader = new RSSExpandedReader();
    RSSExpandedReader secondReader = new RSSExpandedReader();
    try {
      reader.decodeRow2pairs(firstRowNumber, firstRow);
      fail();
    } catch (NotFoundException expected) {
      // ok
    }
    try {
      secondReader.decodeRow2pairs(secondRowNumber, secondRow);
      fail();
    } catch (NotFoundException expected) {
      // ok
    }
    reader.getRows().add(secondReader.getRows().get(0));

    // Re-decoding a duplicate row leaves rows unchanged, so checkRows() does not run
    try {
      reader.decodeRow2pairs(firstRowNumber, firstRow);
      fail();
    } catch (NotFoundException expected) {
      // ok
    }
    assertNotNull(reader.checkRows(false));
  }

  @Test
  public void testCheckRowsStepBudget() {
    int[] sequence = {0, 0, 1, 1, 2, 3, 3, 4, 4, 5, 5};
    int[] copies = {3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 1};

    RSSExpandedReader reader = new RSSExpandedReader();
    int rowNum = 0;
    for (int pos = 0; pos < sequence.length; pos++) {
      for (int c = 0; c < copies[pos]; c++) {
        // Only the last branch has a valid check character (211 * (22 - 4))
        int leftVal = (pos == 0 && c == copies[pos] - 1) ? 211 * (22 - 4) : 100 + rowNum;
        ExpandedPair pair = makePair(sequence[pos], leftVal, 0, 1 + rowNum, 0);
        reader.getRows().add(new ExpandedRow(Collections.singletonList(pair), rowNum, (pos % 2) != 0));
        rowNum++;
      }
    }
    assertNull(reader.checkRows(false));
  }

  @Test
  public void testMustBeLastGuards() {
    ExpandedPair p0 = makePair(0, 211 + 10, 0, 1, 2);
    ExpandedPair p1Null = makePair(1, 2, 3, null);
    ExpandedPair p2 = makePair(1, 3, 4, 4, 1);

    // Interior rightChar == null rejected both across rows and within a row
    RSSExpandedReader reader = new RSSExpandedReader();
    reader.getRows().add(new ExpandedRow(Arrays.asList(p0, p1Null), 0, false));
    reader.getRows().add(new ExpandedRow(Collections.singletonList(p2), 1, false));
    assertNull(reader.checkRows(false));

    reader.reset();
    reader.getRows().add(new ExpandedRow(Arrays.asList(p0, p1Null, p2), 0, false));
    assertNull(reader.checkRows(false));

    // Trailing rightChar == null still allowed
    reader.reset();
    reader.getRows().add(new ExpandedRow(Arrays.asList(p0, makePair(1, 2, 3, 3, 4)), 0, false));
    reader.getRows().add(new ExpandedRow(Collections.singletonList(makePair(1, 4, 1, null)), 1, false));
    assertEquals(3, reader.checkRows(false).size());
  }

  @Test
  public void testRejectStartFromEven() throws Exception {
    // Even-started {A2, A1} row with valid check character (114):
    // quiet+guard | C0 | A2 (even) | C1 (rev) | C2 | A1 (odd) | C3 (rev) | guard+quiet
    int[] runs = {
        4, 1, 1,
        1, 1, 5, 2, 5, 1, 1, 1,
        1, 1, 4, 8, 1,
        8, 1, 3, 1, 1, 1, 1, 1,
        1, 1, 1, 1, 1, 3, 1, 8,
        1, 8, 4, 1, 1,
        8, 1, 3, 1, 1, 1, 1, 1,
        1, 4
    };
    BitArray row = new BitArray();
    boolean black = false;
    for (int run : runs) {
      for (int i = 0; i < run * 2; i++) {
        row.appendBit(black);
      }
      black = !black;
    }

    RSSExpandedReader reader = new RSSExpandedReader();
    try {
      reader.decodeRow(0, row, null);
      fail();
    } catch (NotFoundException expected) {
      // ok
    }
    assertTrue(reader.getRows().get(0).isStartFromEven());
    assertEquals(2, reader.getRows().get(0).getPairs().size());

    reader.getRows().add(new ExpandedRow(Collections.singletonList(makePair(2, 0, 0, 0, 0)), 1, false));
    assertNull(reader.checkRows(false));
    assertNull(reader.checkRows(true));

    // Pre-storing an opposite-parity row with identical pairs must not prevent storing the even-started row
    List<ExpandedPair> evenPairs = reader.getRows().get(0).getPairs();
    reader.reset();
    reader.getRows().add(new ExpandedRow(evenPairs, 0, false));
    try {
      reader.decodeRow(0, row, null);
      fail();
    } catch (NotFoundException expected) {
      // ok
    }
    assertEquals(2, reader.getRows().size());
    assertTrue(reader.getRows().get(1).isStartFromEven());
  }

  private static ExpandedPair makePair(int finderValue, int leftVal, int leftCs, int rightVal, int rightCs) {
    return makePair(finderValue, leftVal, leftCs, new DataCharacter(rightVal, rightCs));
  }

  private static ExpandedPair makePair(int finderValue, int leftVal, int leftCs, DataCharacter right) {
    return new ExpandedPair(
        new DataCharacter(leftVal, leftCs),
        right,
        new FinderPattern(finderValue, new int[] {0, 15}, 0, 15, 0));
  }

}
