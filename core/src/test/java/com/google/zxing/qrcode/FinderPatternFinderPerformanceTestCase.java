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
import com.google.zxing.BufferedImageLuminanceSource;
import com.google.zxing.DecodeHintType;
import com.google.zxing.FormatException;
import com.google.zxing.LuminanceSource;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ResultPointCallback;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.detector.Detector;
import org.junit.Assert;
import org.junit.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Regression tests ensuring images with many spurious finder pattern
 * candidates do not cause the QR detector to hang.
 */
public final class FinderPatternFinderPerformanceTestCase
    extends Assert {

  private static final String IMAGE_PATH =
      "src/test/resources/blackbox/triggeringImage1567.jpg";

  @Test(timeout = 30000)
  public void testNoisyImageDoesNotHang() throws Exception {
    Path file = Paths.get(IMAGE_PATH);
    if (!Files.exists(file)) {
      file = Paths.get("core/").resolve(IMAGE_PATH);
    }
    assertTrue("Test image not found", Files.exists(file));

    BufferedImage image = ImageIO.read(file.toFile());
    assertNotNull("Failed to load test image", image);

    BinaryBitmap bitmap = new BinaryBitmap(
        new HybridBinarizer(
            new BufferedImageLuminanceSource(image)));

    MultiFormatReader reader = new MultiFormatReader();
    try {
      reader.decode(bitmap);
    } catch (NotFoundException e) {
      // Expected: no QR code in the image
    }
    // If we get here without timeout, the test passes
  }

  /**
   * A grid of confirmed (count >= 2) finder patterns with two distinct module sizes
   * defeats haveMultiplyConfirmedCenters() early exit and must not cause O(N^3) blowup.
   */
  @Test(timeout = 10000)
  public void testManyConfirmedFinderPatternsDoesNotHang() throws Exception {
    int size = 900;
    BitMatrix matrix = new BitMatrix(size, size);
    // Alternate module sizes 2 and 3 across the grid so module size deviation always exceeds
    // the 5% threshold in haveMultiplyConfirmedCenters() and scanning runs to completion.
    boolean toggle = false;
    for (int y = 4; y + 21 < size; y += 24) {
      for (int x = 4; x + 21 < size; x += 24) {
        drawFinderPattern(matrix, x, y, toggle ? 3 : 2);
        toggle = !toggle;
      }
    }

    AtomicInteger foundPoints = new AtomicInteger();
    Map<DecodeHintType,?> hints = Collections.singletonMap(
        DecodeHintType.NEED_RESULT_POINT_CALLBACK, (ResultPointCallback) point -> foundPoints.incrementAndGet());
    try {
      new Detector(matrix).detect(hints);
    } catch (NotFoundException | FormatException e) {
      // Expected: no valid QR code in the tiled pattern
    }
    assertTrue("Expected > 1000 candidate patterns to be scanned, got " + foundPoints.get(),
        foundPoints.get() > 1000);
  }

  /**
   * When confirmed candidates exceed the cap, higher-count real finder patterns must be
   * retained over earlier lower-count decoys so an embedded QR code still decodes.
   */
  @Test(timeout = 10000)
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

    // Place the real QR code (moduleSize=7, count ~10) below the decoy row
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
}
