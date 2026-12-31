/*
 * Copyright (C) 2010 ZXing authors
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

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.BufferedImageLuminanceSource;
import com.google.zxing.NotFoundException;
import com.google.zxing.common.AbstractBlackBoxTestCase;
import com.google.zxing.common.BitArray;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.oned.rss.DataCharacter;
import com.google.zxing.oned.rss.FinderPattern;

import org.junit.Assert;
import org.junit.Test;

/**
 * @author Pablo Orduña, University of Deusto (pablo.orduna@deusto.es)
 * @author Eduardo Castillejo, University of Deusto (eduardo.castillejo@deusto.es)
 */
public final class RSSExpandedInternalTestCase extends Assert {

  @Test
  public void testFindFinderPatterns() throws Exception {
    BufferedImage image = readImage("2.png");
    BinaryBitmap binaryMap = new BinaryBitmap(new GlobalHistogramBinarizer(new BufferedImageLuminanceSource(image)));
    int rowNumber = binaryMap.getHeight() / 2;
    BitArray row = binaryMap.getBlackRow(rowNumber, null);
    List<ExpandedPair> previousPairs = new ArrayList<>();

    RSSExpandedReader rssExpandedReader = new RSSExpandedReader();
    ExpandedPair pair1 = rssExpandedReader.retrieveNextPair(row, previousPairs, rowNumber);
    previousPairs.add(pair1);
    FinderPattern finderPattern = pair1.getFinderPattern();
    assertNotNull(finderPattern);
    assertEquals(0, finderPattern.getValue());

    ExpandedPair pair2 = rssExpandedReader.retrieveNextPair(row, previousPairs, rowNumber);
    previousPairs.add(pair2);
    finderPattern = pair2.getFinderPattern();
    assertNotNull(finderPattern);
    assertEquals(1, finderPattern.getValue());

    ExpandedPair pair3 = rssExpandedReader.retrieveNextPair(row, previousPairs, rowNumber);
    previousPairs.add(pair3);
    finderPattern = pair3.getFinderPattern();
    assertNotNull(finderPattern);
    assertEquals(1, finderPattern.getValue());

    try {
      rssExpandedReader.retrieveNextPair(row, previousPairs, rowNumber);
      //   the previous was the last pair
      fail(NotFoundException.class.getName() + " expected");
    } catch (NotFoundException nfe) {
      // ok
    }
  }

  @Test
  public void testRetrieveNextPairPatterns() throws Exception {
    BufferedImage image = readImage("3.png");
    BinaryBitmap binaryMap = new BinaryBitmap(new GlobalHistogramBinarizer(new BufferedImageLuminanceSource(image)));
    int rowNumber = binaryMap.getHeight() / 2;
    BitArray row = binaryMap.getBlackRow(rowNumber, null);
    List<ExpandedPair> previousPairs = new ArrayList<>();

    RSSExpandedReader rssExpandedReader = new RSSExpandedReader();
    ExpandedPair pair1 = rssExpandedReader.retrieveNextPair(row, previousPairs, rowNumber);
    previousPairs.add(pair1);
    FinderPattern finderPattern = pair1.getFinderPattern();
    assertNotNull(finderPattern);
    assertEquals(0, finderPattern.getValue());

    ExpandedPair pair2 = rssExpandedReader.retrieveNextPair(row, previousPairs, rowNumber);
    previousPairs.add(pair2);
    finderPattern = pair2.getFinderPattern();
    assertNotNull(finderPattern);
    assertEquals(0, finderPattern.getValue());
  }

  @Test
  public void testDecodeCheckCharacter() throws Exception {
    BufferedImage image = readImage("3.png");
    BinaryBitmap binaryMap = new BinaryBitmap(new GlobalHistogramBinarizer(new BufferedImageLuminanceSource(image)));
    BitArray row = binaryMap.getBlackRow(binaryMap.getHeight() / 2, null);

    int[] startEnd = {145, 243}; //image pixels where the A1 pattern starts (at 124) and ends (at 214)
    int value = 0; // A
    FinderPattern finderPatternA1 = new FinderPattern(value, startEnd, startEnd[0], startEnd[1], image.getHeight() / 2);
    //{1, 8, 4, 1, 1};
    RSSExpandedReader rssExpandedReader = new RSSExpandedReader();
    DataCharacter dataCharacter = rssExpandedReader.decodeDataCharacter(row, finderPatternA1, true, true);

    assertEquals(98, dataCharacter.getValue());
  }

  @Test
  public void testDecodeDataCharacter() throws Exception {
    BufferedImage image = readImage("3.png");
    BinaryBitmap binaryMap = new BinaryBitmap(new GlobalHistogramBinarizer(new BufferedImageLuminanceSource(image)));
    BitArray row = binaryMap.getBlackRow(binaryMap.getHeight() / 2, null);

    int[] startEnd = {145, 243}; //image pixels where the A1 pattern starts (at 124) and ends (at 214)
    int value = 0; // A
    FinderPattern finderPatternA1 = new FinderPattern(value, startEnd, startEnd[0], startEnd[1], image.getHeight() / 2);
    //{1, 8, 4, 1, 1};
    RSSExpandedReader rssExpandedReader = new RSSExpandedReader();
    DataCharacter dataCharacter = rssExpandedReader.decodeDataCharacter(row, finderPatternA1, true, false);

    assertEquals(19, dataCharacter.getValue());
    assertEquals(1007, dataCharacter.getChecksumPortion());
  }

  @Test
  public void testDecodeDataCharacterBounds() throws Exception {
    RSSExpandedReader reader = new RSSExpandedReader();

    // Group 4 maximum valid 12-bit value (3988 + 107 = 4095)
    assertEquals(4095, decodeRightChar(reader, new int[] {1, 1, 1, 1}, new int[] {3, 3, 5, 2}).getValue());

    // Group 4 value 4096 (3988 + 108) would lose bit 12 in BitArrayBuilder
    assertInvalidRightChar(reader, new int[] {1, 1, 1, 1}, new int[] {3, 3, 6, 1});

    // Group 1 oddCounts[0] == 5 (> 4) collides with group 2
    assertInvalidRightChar(reader, new int[] {5, 1, 1, 3}, new int[] {1, 1, 2, 3});

    // Group 2 oddCounts = {2, 2, 2, 2} violates noNarrow (no width-1 element)
    assertInvalidRightChar(reader, new int[] {2, 2, 2, 2}, new int[] {1, 2, 3, 3});

    // Group 1 oddCounts[1] == 6 exceeds SYMBOL_WIDEST[1] == 5
    assertInvalidRightChar(reader, new int[] {1, 6, 1, 2}, new int[] {1, 1, 2, 3});

    // Post-adjustment decrement drops evenCounts[1] from 1 to 0
    assertInvalidRightChar(reader, new int[] {10, 20, 20, 30}, new int[] {28, 6, 28, 28});
  }

  private static DataCharacter decodeRightChar(RSSExpandedReader reader,
                                               int[] oddRuns,
                                               int[] evenRuns) throws NotFoundException {
    int totalCharPixels = 0;
    for (int i = 0; i < 4; i++) {
      totalCharPixels += oddRuns[i] + evenRuns[i];
    }
    int finderPixels = (totalCharPixels * 15) / 17;
    BitArray row = new BitArray(finderPixels + totalCharPixels + 2);
    int pos = finderPixels;
    boolean black = true;
    // Right character runs are recorded forward then reversed: even[3], odd[3], ..., even[0], odd[0]
    for (int i = 3; i >= 0; i--) {
      int evenWidth = evenRuns[i];
      if (black) {
        row.setRange(pos, pos + evenWidth);
      }
      pos += evenWidth;
      black = !black;
      int oddWidth = oddRuns[i];
      if (black) {
        row.setRange(pos, pos + oddWidth);
      }
      pos += oddWidth;
      black = !black;
    }
    if (black) {
      row.set(pos);
    }
    FinderPattern finder = new FinderPattern(0, new int[] {0, finderPixels}, 0, finderPixels, 0);
    return reader.decodeDataCharacter(row, finder, true, false);
  }

  private static void assertInvalidRightChar(RSSExpandedReader reader, int[] oddRuns, int[] evenRuns) {
    try {
      decodeRightChar(reader, oddRuns, evenRuns);
      fail("Expected NotFoundException");
    } catch (NotFoundException expected) {
      // expected
    }
  }

  private static BufferedImage readImage(String fileName) throws IOException {
    Path path = AbstractBlackBoxTestCase.buildTestBase("src/test/resources/blackbox/rssexpanded-1/").resolve(fileName);
    return ImageIO.read(path.toFile());
  }

}
