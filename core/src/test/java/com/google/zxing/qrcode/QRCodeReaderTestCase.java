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

package com.google.zxing.qrcode;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ResultPointCallback;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;

import org.junit.Assert;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Decodes the output of {@link QRCodeWriter} after drawing it as a clean bitmap.
 */
public final class QRCodeReaderTestCase extends Assert {

  /**
   * When drawn with 4 pixels per module, the data of "6ywm" holds a pattern that looks like a finder
   * pattern, directly under the top left one. It must not be taken for the bottom left corner.
   */
  @Test
  public void testPatternInDataIsNotACorner() throws Exception {
    assertEquals("6ywm", encodeAndDecode("6ywm", 4));
  }

  @Test
  public void testPatternInDataIsNotACornerBesidePattern() throws Exception {
    assertEquals("GG]DW*27?zS8", encodeAndDecode("GG]DW*27?zS8", 4));
  }

  /**
   * When confirmed candidates exceed the cap, higher-count real finder patterns must be
   * retained over earlier lower-count decoys so an embedded QR code still decodes.
   */
  @Test
  public void testTopCountRetentionDecodesEmbeddedQRCode() throws Exception {
    String payload = "top-count-retention-test";
    BitMatrix qr = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0);
    int qrModuleSize = 7;
    int qrPixelSize = qr.getWidth() * qrModuleSize;
    int width = 2600;
    int height = qrPixelSize + 100;
    BitMatrix matrix = new BitMatrix(width, height);

    // Two initial patterns at the top trigger hasSkipped=true and iSkip=2 before the main decoy row
    drawFinderPattern(matrix, 4, 4, 2);
    drawFinderPattern(matrix, 26, 4, 3);

    // Place > 100 collinear confirmed decoy patterns with alternating module sizes (2 and 3)
    // so haveMultiplyConfirmedCenters() cannot exit early, and all are scanned before the QR code.
    int x = 4;
    boolean toggle = false;
    while (x + 21 < width) {
      int modSize = toggle ? 3 : 2;
      drawFinderPattern(matrix, x, 34, modSize);
      x += modSize * 7 + 4;
      toggle = !toggle;
    }

    // Place the real QR code (moduleSize=7, higher count) below the decoy row
    int qrLeft = 16;
    int qrTop = 70;
    for (int y = 0; y < qr.getHeight(); y++) {
      for (int qx = 0; qx < qr.getWidth(); qx++) {
        if (qr.get(qx, y)) {
          matrix.setRegion(qrLeft + qx * qrModuleSize, qrTop + y * qrModuleSize,
              qrModuleSize, qrModuleSize);
        }
      }
    }

    byte[] pixels = new byte[width * height];
    Arrays.fill(pixels, (byte) 0xFF);
    for (int y = 0; y < height; y++) {
      for (int px = 0; px < width; px++) {
        if (matrix.get(px, y)) {
          pixels[y * width + px] = 0;
        }
      }
    }
    AtomicInteger foundPoints = new AtomicInteger();
    Map<DecodeHintType,?> hints = Collections.singletonMap(
        DecodeHintType.NEED_RESULT_POINT_CALLBACK, (ResultPointCallback) point -> foundPoints.incrementAndGet());
    LuminanceSource source = new PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false);
    BinaryBitmap bitmap = new BinaryBitmap(new GlobalHistogramBinarizer(source));
    assertEquals(payload, new QRCodeReader().decode(bitmap, hints).getText());
    assertTrue("Expected > 100 candidates so cap is exercised, got " + foundPoints.get(),
        foundPoints.get() > 100);
  }

  private static void drawFinderPattern(BitMatrix matrix, int left, int top, int moduleSize) {
    for (int my = 0; my < 7; my++) {
      for (int mx = 0; mx < 7; mx++) {
        boolean black = my == 0 || my == 6 || mx == 0 || mx == 6 ||
            (my >= 2 && my <= 4 && mx >= 2 && mx <= 4);
        if (black) {
          matrix.setRegion(left + mx * moduleSize, top + my * moduleSize, moduleSize, moduleSize);
        }
      }
    }
  }

  private static String encodeAndDecode(String contents, int pixelsPerModule) throws Exception {
    BitMatrix matrix = new QRCodeWriter().encode(contents, BarcodeFormat.QR_CODE, 0, 0);
    int quietZone = 4;
    int size = (matrix.getWidth() + 2 * quietZone) * pixelsPerModule;
    byte[] pixels = new byte[size * size];
    Arrays.fill(pixels, (byte) 0xFF);
    for (int y = 0; y < size; y++) {
      for (int x = 0; x < size; x++) {
        int moduleX = x / pixelsPerModule - quietZone;
        int moduleY = y / pixelsPerModule - quietZone;
        if (moduleX >= 0 && moduleX < matrix.getWidth() &&
            moduleY >= 0 && moduleY < matrix.getHeight() && matrix.get(moduleX, moduleY)) {
          pixels[y * size + x] = 0;
        }
      }
    }
    LuminanceSource source = new PlanarYUVLuminanceSource(pixels, size, size, 0, 0, size, size, false);
    return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
  }

}
