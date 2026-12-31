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
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import org.junit.Assert;
import org.junit.Test;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;

/**
 * Tests {@link MultiFormatUPCEANReader}.
 */
public final class MultiFormatUPCEANReaderTestCase extends Assert {

  @Test
  public void testConstructorHintsExcludeUPCAWhenDecodeCalledWithoutHints() throws Exception {
    String ean13 = "0123456789012";
    BinaryBitmap bitmap = encodeEAN13Bitmap(ean13);

    // Excluding UPC_A in the constructor must still be honored when decode(bitmap) passes hints == null.
    Map<DecodeHintType,?> ean13Only =
        Collections.singletonMap(DecodeHintType.POSSIBLE_FORMATS, EnumSet.of(BarcodeFormat.EAN_13));
    Result ean13Result = new MultiFormatUPCEANReader(ean13Only).decode(bitmap);
    assertEquals(BarcodeFormat.EAN_13, ean13Result.getBarcodeFormat());
    assertEquals(ean13, ean13Result.getText());

    // Including both EAN_13 and UPC_A still converts '0'-prefixed EAN-13 to UPC_A.
    Map<DecodeHintType,?> both = Collections.singletonMap(
        DecodeHintType.POSSIBLE_FORMATS, EnumSet.of(BarcodeFormat.EAN_13, BarcodeFormat.UPC_A));
    Result upcaResult = new MultiFormatUPCEANReader(both).decode(bitmap);
    assertEquals(BarcodeFormat.UPC_A, upcaResult.getBarcodeFormat());
    assertEquals("123456789012", upcaResult.getText());

    // Default constructor with per-call EAN_13-only hints must still suppress UPC_A conversion.
    Result perCallRestricted = new MultiFormatUPCEANReader(null).decode(bitmap, ean13Only);
    assertEquals(BarcodeFormat.EAN_13, perCallRestricted.getBarcodeFormat());
    assertEquals(ean13, perCallRestricted.getText());
  }

  private static BinaryBitmap encodeEAN13Bitmap(String contents) {
    BitMatrix matrix = new EAN13Writer().encode(contents, BarcodeFormat.EAN_13, 0, 10);
    int width = matrix.getWidth();
    int height = matrix.getHeight();
    int[] pixels = new int[width * height];
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        pixels[y * width + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
      }
    }
    return new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, height, pixels)));
  }

}
