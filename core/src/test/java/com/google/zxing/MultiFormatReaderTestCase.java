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

package com.google.zxing;

import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.oned.Code128Writer;
import com.google.zxing.qrcode.QRCodeWriter;
import org.junit.Assert;
import org.junit.Test;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Tests {@link MultiFormatReader}.
 */
public final class MultiFormatReaderTestCase extends Assert {

  @Test
  public void testAlsoInvertedDoesNotMutateMatrixAndSupports1D() throws Exception {
    // 1. Failing ALSO_INVERTED decode must leave the caller's cached BitMatrix unchanged
    int w = 40;
    int h = 40;
    int[] blank = new int[w * h];
    for (int i = 0; i < blank.length; i++) {
      blank[i] = (i % 2 == 0) ? 0xFFFFFFFF : 0xFF000000;
    }
    BinaryBitmap blankBitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w, h, blank)));
    BitMatrix before = blankBitmap.getBlackMatrix().clone();
    Map<DecodeHintType,Object> hints = new EnumMap<>(DecodeHintType.class);
    hints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);
    try {
      new MultiFormatReader().decode(blankBitmap, hints);
      fail("Expected NotFoundException");
    } catch (NotFoundException expected) {
      // expected
    }
    assertEquals(before, blankBitmap.getBlackMatrix());

    // 2. Inverted 2D QR code decodes without mutating original bitmap
    BitMatrix qr = new QRCodeWriter().encode("hello", BarcodeFormat.QR_CODE, 100, 100);
    BinaryBitmap invertedQr = toInvertedBitmap(qr, 0);
    BitMatrix qrBefore = invertedQr.getBlackMatrix().clone();
    Result qrResult = new MultiFormatReader().decode(invertedQr, hints);
    assertEquals("hello", qrResult.getText());
    assertEquals(qrBefore, invertedQr.getBlackMatrix());

    // 3. Inverted 1D Code 128 decodes when ALSO_INVERTED is set
    BitMatrix code128 = new Code128Writer().encode("ZXING123", BarcodeFormat.CODE_128, 200, 50);
    BinaryBitmap inverted1D = toInvertedBitmap(code128, 10);
    Map<DecodeHintType,Object> oneDHints = new EnumMap<>(DecodeHintType.class);
    oneDHints.put(DecodeHintType.ALSO_INVERTED, Boolean.TRUE);
    oneDHints.put(DecodeHintType.POSSIBLE_FORMATS, Collections.singletonList(BarcodeFormat.CODE_128));
    Result oneDResult = new MultiFormatReader().decode(inverted1D, oneDHints);
    assertEquals("ZXING123", oneDResult.getText());
  }

  private static BinaryBitmap toInvertedBitmap(BitMatrix matrix, int pad) {
    int width = matrix.getWidth() + 2 * pad;
    int height = matrix.getHeight() + 2 * pad;
    int[] pixels = new int[width * height];
    for (int y = 0; y < matrix.getHeight(); y++) {
      for (int x = 0; x < matrix.getWidth(); x++) {
        // Inverted: barcode modules are white on black background
        pixels[(y + pad) * width + (x + pad)] = matrix.get(x, y) ? 0xFFFFFFFF : 0xFF000000;
      }
    }
    return new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, height, pixels)));
  }

}
