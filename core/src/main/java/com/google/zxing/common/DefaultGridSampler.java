/*
 * Copyright 2007 ZXing authors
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

import com.google.zxing.NotFoundException;

/**
 * @author Sean Owen
 */
public final class DefaultGridSampler extends GridSampler {

  @Override
  public BitMatrix sampleGrid(BitMatrix image,
                              int dimensionX,
                              int dimensionY,
                              float p1ToX, float p1ToY,
                              float p2ToX, float p2ToY,
                              float p3ToX, float p3ToY,
                              float p4ToX, float p4ToY,
                              float p1FromX, float p1FromY,
                              float p2FromX, float p2FromY,
                              float p3FromX, float p3FromY,
                              float p4FromX, float p4FromY) throws NotFoundException {

    PerspectiveTransform transform = PerspectiveTransform.quadrilateralToQuadrilateral(
        p1ToX, p1ToY, p2ToX, p2ToY, p3ToX, p3ToY, p4ToX, p4ToY,
        p1FromX, p1FromY, p2FromX, p2FromY, p3FromX, p3FromY, p4FromX, p4FromY);

    return sampleGrid(image, dimensionX, dimensionY, transform);
  }

  @Override
  public BitMatrix sampleGrid(BitMatrix image,
                              int dimensionX,
                              int dimensionY,
                              PerspectiveTransform transform) throws NotFoundException {
    if (dimensionX <= 0 || dimensionY <= 0 || dimensionX > Integer.MAX_VALUE / 2) {
      throw NotFoundException.getNotFoundInstance();
    }
    BitMatrix bits = new BitMatrix(dimensionX, dimensionY);
    int[] matrixBits = bits.getBits();
    int rowSize = bits.getRowSize();
    int imageWidth = image.getWidth();
    int imageHeight = image.getHeight();
    float[] points = new float[2 * dimensionX];
    int max = points.length;
    for (int y = 0; y < dimensionY; y++) {
      transform.transformRow(points, y + 0.5f);
      // Quick check to see if points transformed to something inside the image;
      // sufficient to check the endpoints
      checkAndNudgePoints(image, points);
      // Pack 32 sampled modules into each int word to write matrixBits once per word instead of per set bit.
      // Java masks shift counts on int to (bit & 31), so (1 << bit) places each module at its bit offset in word.
      int rowOffset = y * rowSize;
      int word = 0;
      for (int x = 0, bit = 0; x < max; x += 2, bit++) {
        float fx = points[x];
        float fy = points[x + 1];
        if (!Float.isFinite(fx) || !Float.isFinite(fy)) {
          throw NotFoundException.getNotFoundInstance();
        }
        int ix = (int) fx;
        int iy = (int) fy;
        // Verify each interior point explicitly so twisted transforms cannot silently read
        // padding bits or alias into adjacent rows in BitMatrix.get().
        if (ix < 0 || ix >= imageWidth || iy < 0 || iy >= imageHeight) {
          throw NotFoundException.getNotFoundInstance();
        }
        if (image.get(ix, iy)) {
          // Black(-ish) pixel
          word |= 1 << bit;
        }
        if ((bit & 31) == 31) {
          matrixBits[rowOffset + (bit >>> 5)] = word;
          word = 0;
        }
      }
      if (word != 0) {
        matrixBits[rowOffset + ((dimensionX - 1) >>> 5)] = word;
      }
    }
    return bits;
  }

}
