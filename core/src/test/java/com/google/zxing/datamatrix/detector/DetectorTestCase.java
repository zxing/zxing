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

package com.google.zxing.datamatrix.detector;

import com.google.zxing.NotFoundException;
import com.google.zxing.ResultPoint;
import com.google.zxing.common.BitMatrix;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests {@link Detector}.
 */
public final class DetectorTestCase extends Assert {

  @Test
  public void testTransitionsBetweenClampsOutOfBoundsCoordinates() throws Exception {
    // 20x20 matrix (large enough for WhiteRectangleDetector's INIT_SIZE = 10)
    // with alternating vertical stripes on row 0 and row 19, and horizontal stripes on col 0 and col 19.
    BitMatrix image = new BitMatrix(20, 20);
    for (int i = 0; i < 20; i += 2) {
      image.set(i, 0);
      image.set(i, 19);
      image.set(0, i);
      image.set(19, i);
    }

    Detector detector = new Detector(image);

    // fromY == height (steep vertical line from bottom out-of-bounds to top)
    int expectedVertical = detector.transitionsBetween(new ResultPoint(19, 19), new ResultPoint(19, 0));
    assertTrue(expectedVertical > 0);
    assertEquals(expectedVertical, detector.transitionsBetween(new ResultPoint(19, 20), new ResultPoint(19, 0)));
    assertEquals(expectedVertical, detector.transitionsBetween(new ResultPoint(20, 20), new ResultPoint(20, -1)));

    // fromX / toX >= width (non-steep horizontal line along bottom edge)
    int expectedHorizontal = detector.transitionsBetween(new ResultPoint(0, 19), new ResultPoint(19, 19));
    assertTrue(expectedHorizontal > 0);
    assertEquals(expectedHorizontal, detector.transitionsBetween(new ResultPoint(0, 20), new ResultPoint(20, 20)));
    assertEquals(expectedHorizontal, detector.transitionsBetween(new ResultPoint(-1, 20), new ResultPoint(25, 20)));

    // Negative coordinates on both axes clamp to row 0 / col 0
    assertEquals(detector.transitionsBetween(new ResultPoint(0, 0), new ResultPoint(19, 0)),
        detector.transitionsBetween(new ResultPoint(-5, -2), new ResultPoint(25, -2)));
    assertEquals(detector.transitionsBetween(new ResultPoint(0, 19), new ResultPoint(0, 0)),
        detector.transitionsBetween(new ResultPoint(-2, 25), new ResultPoint(-2, -5)));
  }

  @Test
  public void testDetectRejectsOutOfRangeDimensions() throws Exception {
    // Sanity check: valid 14x14 synthetic finder pattern is detected with expected dimensions
    BitMatrix valid = createSyntheticFinder(14, 4, 16);
    BitMatrix detected = new Detector(valid).detect().getBits();
    assertEquals(14, detected.getWidth());
    assertEquals(14, detected.getHeight());

    // Oversized synthetic finder pattern (200x200 modules > 144 max) must fail before grid sampling
    BitMatrix oversized = createSyntheticFinder(200, 1, 20);
    try {
      new Detector(oversized).detect();
      fail("Expected NotFoundException for detected dimension > 144");
    } catch (NotFoundException expected) {
      // expected
    }

    // Undersized synthetic finder pattern (6x6 modules < 8 min, scaled so WhiteRectangleDetector finds it)
    BitMatrix undersized = createSyntheticFinder(6, 4, 16);
    try {
      new Detector(undersized).detect();
      fail("Expected NotFoundException for detected dimension < 8");
    } catch (NotFoundException expected) {
      // expected
    }
  }

  private static BitMatrix createSyntheticFinder(int modules, int scale, int pad) {
    int boxSize = modules * scale;
    int imageSize = boxSize + 2 * pad;
    BitMatrix image = new BitMatrix(imageSize, imageSize);
    for (int m = 0; m < modules; m++) {
      // Solid left and bottom L-finder bars
      image.setRegion(pad, pad + m * scale, scale, scale);
      image.setRegion(pad + m * scale, pad + (modules - 1) * scale, scale, scale);
      // Alternating top and right timing edges
      if ((m & 1) == 0) {
        image.setRegion(pad + m * scale, pad, scale, scale);
        image.setRegion(pad + (modules - 1) * scale, pad + (modules - 1 - m) * scale, scale, scale);
      }
    }
    return image;
  }

}
