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

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.NotFoundException;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.ResultMetadataType;
import com.google.zxing.ResultPoint;
import com.google.zxing.common.BitArray;
import com.google.zxing.common.GlobalHistogramBinarizer;
import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/**
 * Tests {@link OneDReader}.
 */
public final class OneDReaderTestCase extends Assert {

  @Test
  public void testResetCalledBeforeRotatedRetry() throws Exception {
    int width = 10;
    int height = 4;
    int[] pixels = new int[width * height];
    Arrays.fill(pixels, 0xFFFFFFFF);
    BinaryBitmap bitmap = new BinaryBitmap(
        new GlobalHistogramBinarizer(new RGBLuminanceSource(width, height, pixels)));

    final int[] resetCalls = {0};
    OneDReader statefulReader = new OneDReader() {
      private boolean hasStaleState;

      @Override
      public Result decodeRow(int rowNumber, BitArray row, Map<DecodeHintType,?> hints)
          throws NotFoundException {
        // Unrotated image has width 10; rotated 90 degrees CCW has width 4.
        if (row.getSize() == width) {
          hasStaleState = true;
          throw NotFoundException.getNotFoundInstance();
        }
        assertFalse("State from unrotated pass leaked into rotated retry", hasStaleState);
        return new Result(
            "ROTATED",
            null,
            new ResultPoint[] {new ResultPoint(1, rowNumber), new ResultPoint(3, rowNumber)},
            BarcodeFormat.CODE_128);
      }

      @Override
      public void reset() {
        resetCalls[0]++;
        hasStaleState = false;
      }
    };

    Map<DecodeHintType,?> hints = Collections.singletonMap(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    Result result = statefulReader.decode(bitmap, hints);
    assertEquals(1, resetCalls[0]);
    assertEquals("ROTATED", result.getText());
    assertEquals(270, result.getResultMetadata().get(ResultMetadataType.ORIENTATION));
  }

}
