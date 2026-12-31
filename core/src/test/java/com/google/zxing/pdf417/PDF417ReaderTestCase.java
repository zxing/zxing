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

package com.google.zxing.pdf417;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.EncodeHintType;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.pdf417.detector.Detector;
import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/**
 * Tests {@link PDF417Reader}.
 */
public final class PDF417ReaderTestCase extends Assert {

  @Test
  public void testDecodeMultipleSkipsCorruptedCandidate() throws Exception {
    Map<EncodeHintType,Object> hints = new EnumMap<>(EncodeHintType.class);
    hints.put(EncodeHintType.ERROR_CORRECTION, 0);
    hints.put(EncodeHintType.MARGIN, 0);

    PDF417Writer writer = new PDF417Writer();
    BitMatrix first = writer.encode("FIRST SYMBOL", BarcodeFormat.PDF_417, 200, 100, hints);
    BitMatrix second = writer.encode("SECOND SYMBOL", BarcodeFormat.PDF_417, 200, 100, hints);

    // Corrupting the first detected symbol must not prevent decoding the second
    BinaryBitmap firstCorrupted = combineVertically(corruptMiddleColumns(first), second);
    assertEquals(2, Detector.detect(firstCorrupted, null, true).getPoints().size());
    Result[] afterFirstCorrupted = new PDF417Reader().decodeMultiple(firstCorrupted);
    assertEquals(1, afterFirstCorrupted.length);
    assertEquals("SECOND SYMBOL", afterFirstCorrupted[0].getText());

    // Corrupting the second detected symbol must not discard the already-decoded first
    BinaryBitmap secondCorrupted = combineVertically(first, corruptMiddleColumns(second));
    assertEquals(2, Detector.detect(secondCorrupted, null, true).getPoints().size());
    Result[] afterSecondCorrupted = new PDF417Reader().decodeMultiple(secondCorrupted);
    assertEquals(1, afterSecondCorrupted.length);
    assertEquals("FIRST SYMBOL", afterSecondCorrupted[0].getText());
  }

  private static BitMatrix corruptMiddleColumns(BitMatrix original) {
    BitMatrix corrupted = original.clone();
    int startX = corrupted.getWidth() * 2 / 5;
    int endX = corrupted.getWidth() * 3 / 5;
    for (int y = 0; y < corrupted.getHeight(); y++) {
      for (int x = startX; x < endX; x++) {
        corrupted.flip(x, y);
      }
    }
    return corrupted;
  }

  private static BinaryBitmap combineVertically(BitMatrix top, BitMatrix bottom) {
    int margin = 16;
    int gap = 40; // must exceed Detector.SKIPPED_ROW_COUNT_MAX (25) so symbols are detected separately
    int width = Math.max(top.getWidth(), bottom.getWidth()) + 2 * margin;
    int height = top.getHeight() + bottom.getHeight() + gap + 2 * margin;
    int[] pixels = new int[width * height];
    Arrays.fill(pixels, 0xFFFFFFFF);
    drawMatrix(top, pixels, width, margin, margin);
    drawMatrix(bottom, pixels, width, margin, margin + top.getHeight() + gap);
    return new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, height, pixels)));
  }

  private static void drawMatrix(BitMatrix matrix, int[] pixels, int imageWidth, int offsetX, int offsetY) {
    for (int y = 0; y < matrix.getHeight(); y++) {
      for (int x = 0; x < matrix.getWidth(); x++) {
        if (matrix.get(x, y)) {
          pixels[(offsetY + y) * imageWidth + (offsetX + x)] = 0xFF000000;
        }
      }
    }
  }

}
