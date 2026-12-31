/*
 * Copyright 2016 ZXing authors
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

package com.google.zxing.multi.qrcode;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.BufferedImageLuminanceSource;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.NotFoundException;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.ResultMetadataType;
import com.google.zxing.ResultPoint;
import com.google.zxing.ResultPointCallback;
import com.google.zxing.common.AbstractBlackBoxTestCase;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.MultipleBarcodeReader;
import com.google.zxing.multi.qrcode.detector.MultiDetector;
import com.google.zxing.multi.qrcode.detector.MultiFinderPatternFinder;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.detector.FinderPatternInfo;
import org.junit.Assert;
import org.junit.Test;

/**
 * Tests {@link QRCodeMultiReader}.
 */
public final class MultiQRCodeTestCase extends Assert {

  @Test
  public void testMultiQRCodes() throws Exception {
    // Very basic test for now
    Path testBase = AbstractBlackBoxTestCase.buildTestBase("src/test/resources/blackbox/multi-qrcode-1");

    Path testImage = testBase.resolve("1.png");
    BufferedImage image = ImageIO.read(testImage.toFile());
    LuminanceSource source = new BufferedImageLuminanceSource(image);
    BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));

    MultipleBarcodeReader reader = new QRCodeMultiReader();
    Result[] results = reader.decodeMultiple(bitmap);
    assertNotNull(results);
    assertEquals(4, results.length);

    Collection<String> barcodeContents = new HashSet<>();
    for (Result result : results) {
      barcodeContents.add(result.getText());
      assertEquals(BarcodeFormat.QR_CODE, result.getBarcodeFormat());
      assertNotNull(result.getResultMetadata());
    }
    Collection<String> expectedContents = new HashSet<>();
    expectedContents.add("You earned the class a 5 MINUTE DANCE PARTY!!  Awesome!  Way to go!  Let's boogie!");
    expectedContents.add("You earned the class 5 EXTRA MINUTES OF RECESS!!  Fabulous!!  Way to go!!");
    expectedContents.add(
        "You get to SIT AT MRS. SIGMON'S DESK FOR A DAY!!  Awesome!!  Way to go!! Guess I better clean up! :)");
    expectedContents.add("You get to CREATE OUR JOURNAL PROMPT FOR THE DAY!  Yay!  Way to go!  ");
    assertEquals(expectedContents, barcodeContents);
  }

  @Test
  public void testProcessStructuredAppend() {
    Result sa1 = new Result("SA1", new byte[]{}, new ResultPoint[]{}, BarcodeFormat.QR_CODE);
    Result sa2 = new Result("SA2", new byte[]{}, new ResultPoint[]{}, BarcodeFormat.QR_CODE);
    Result sa3 = new Result("SA3", new byte[]{}, new ResultPoint[]{}, BarcodeFormat.QR_CODE);
    sa1.putMetadata(ResultMetadataType.STRUCTURED_APPEND_SEQUENCE, 2);
    sa1.putMetadata(ResultMetadataType.ERROR_CORRECTION_LEVEL, "L");
    sa2.putMetadata(ResultMetadataType.STRUCTURED_APPEND_SEQUENCE, (1 << 4) + 2);
    sa2.putMetadata(ResultMetadataType.ERROR_CORRECTION_LEVEL, "L");
    sa3.putMetadata(ResultMetadataType.STRUCTURED_APPEND_SEQUENCE, (2 << 4) + 2);
    sa3.putMetadata(ResultMetadataType.ERROR_CORRECTION_LEVEL, "L");

    Result nsa = new Result("NotSA", new byte[]{}, new ResultPoint[]{}, BarcodeFormat.QR_CODE);
    nsa.putMetadata(ResultMetadataType.ERROR_CORRECTION_LEVEL, "L");

    List<Result> inputs = Arrays.asList(sa3, sa1, nsa, sa2);

    List<Result> results = QRCodeMultiReader.processStructuredAppend(inputs);
    assertNotNull(results);
    assertEquals(2, results.size());

    Collection<String> barcodeContents = new HashSet<>();
    for (Result result : results) {
      barcodeContents.add(result.getText());
    }
    Collection<String> expectedContents = new HashSet<>();
    expectedContents.add("SA1SA2SA3");
    expectedContents.add("NotSA");
    assertEquals(expectedContents, barcodeContents);
  }

  @Test
  public void testProcessStructuredAppendGroupsAndIncomplete() {
    // Sequence A: total 2, parity 0x11 (complete, plus a duplicate of index 0)
    Result a0 = makeSA("A0", 0, 2, 0x11, 1, "]Q1");
    Result a0Dup = makeSA("A0DUP", 0, 2, 0x11, 2, "]Q1");
    Result a1 = makeSA("A1", 1, 2, 0x11, 3, "]Q1");
    // Sequence B: total 3, parity 0x22 (complete)
    Result b0 = makeSA("B0", 0, 3, 0x22, 0, "]Q1");
    Result b1 = makeSA("B1", 1, 3, 0x22, 1, "]Q1");
    Result b2 = makeSA("B2", 2, 3, 0x22, 2, "]Q1");
    // Sequence C: total 2, parity 0x33 (incomplete - only index 0)
    Result c0 = makeSA("C0", 0, 2, 0x33, 0, "]Q1");

    List<Result> results = QRCodeMultiReader.processStructuredAppend(
        Arrays.asList(b2, a1, c0, b0, a0, a0Dup, b1));
    assertEquals(3, results.size());

    Collection<String> texts = new HashSet<>();
    for (Result result : results) {
      texts.add(result.getText());
      if ("A0A1".equals(result.getText())) {
        assertEquals(0x11, result.getResultMetadata().get(ResultMetadataType.STRUCTURED_APPEND_PARITY));
        assertEquals("]Q1", result.getResultMetadata().get(ResultMetadataType.SYMBOLOGY_IDENTIFIER));
        assertEquals(4, result.getResultMetadata().get(ResultMetadataType.ERRORS_CORRECTED));
      } else if ("C0".equals(result.getText())) {
        assertTrue(result.getResultMetadata().containsKey(ResultMetadataType.STRUCTURED_APPEND_SEQUENCE));
      }
    }
    assertEquals(new HashSet<>(Arrays.asList("A0A1", "B0B1B2", "C0")), texts);
  }

  @Test(timeout = 10000)
  public void testTiledFinderPatternsBounded() throws Exception {
    int size = 520;
    BitMatrix matrix = new BitMatrix(size, size);
    for (int y = 4; y + 14 < size; y += 16) {
      for (int x = 4; x + 14 < size; x += 16) {
        drawFinderPattern(matrix, x, y, 2);
      }
    }

    AtomicInteger foundPoints = new AtomicInteger();
    Map<DecodeHintType,?> hints = Collections.singletonMap(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    FinderPatternInfo[] infos = new MultiFinderPatternFinder(
        matrix, point -> foundPoints.incrementAndGet()).findMulti(hints);
    assertTrue("Expected > 500 candidates to be scanned, got " + foundPoints.get(), foundPoints.get() > 500);
    assertTrue("Expected non-empty bounded results, got " + infos.length, infos.length > 0 && infos.length <= 256);

    try {
      new MultiDetector(matrix).detectMulti(hints);
    } catch (NotFoundException e) {
      // Acceptable if no candidate grid passes detection
    }
  }

  @Test(timeout = 10000)
  public void testTopCountRetentionDecodesEmbeddedQRCode() throws Exception {
    String payload = "multi-top-count-retention";
    BitMatrix qr = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0);
    int qrModuleSize = 6;
    int qrPixelSize = qr.getWidth() * qrModuleSize;
    int width = 2000;
    int height = qrPixelSize + 60;
    BitMatrix matrix = new BitMatrix(width, height);

    // Place > 100 confirmed decoys (moduleSize=2, count=2 under TRY_HARDER) before the QR code
    for (int x = 4; x + 14 < width; x += 16) {
      drawFinderPattern(matrix, x, 4, 2);
    }

    int qrLeft = 16;
    int qrTop = 30;
    for (int y = 0; y < qr.getHeight(); y++) {
      for (int x = 0; x < qr.getWidth(); x++) {
        if (qr.get(x, y)) {
          matrix.setRegion(qrLeft + x * qrModuleSize, qrTop + y * qrModuleSize, qrModuleSize, qrModuleSize);
        }
      }
    }

    byte[] pixels = new byte[width * height];
    Arrays.fill(pixels, (byte) 0xFF);
    for (int y = 0; y < height; y++) {
      for (int x = 0; x < width; x++) {
        if (matrix.get(x, y)) {
          pixels[y * width + x] = 0;
        }
      }
    }

    AtomicInteger foundPoints = new AtomicInteger();
    Map<DecodeHintType,Object> hints = new EnumMap<>(DecodeHintType.class);
    hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
    hints.put(DecodeHintType.NEED_RESULT_POINT_CALLBACK,
        (ResultPointCallback) point -> foundPoints.incrementAndGet());
    LuminanceSource source = new PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false);
    BinaryBitmap bitmap = new BinaryBitmap(new GlobalHistogramBinarizer(source));
    Result[] results = new QRCodeMultiReader().decodeMultiple(bitmap, hints);
    assertEquals(1, results.length);
    assertEquals(payload, results[0].getText());
    assertTrue("Expected > 100 candidates so cap is exercised, got " + foundPoints.get(), foundPoints.get() > 100);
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

  private static Result makeSA(String text, int index, int total, int parity, int errorsCorrected, String symId) {
    Result r = new Result(text, new byte[0], new ResultPoint[0], BarcodeFormat.QR_CODE);
    r.putMetadata(ResultMetadataType.STRUCTURED_APPEND_SEQUENCE, (index << 4) | (total - 1));
    r.putMetadata(ResultMetadataType.STRUCTURED_APPEND_PARITY, parity);
    r.putMetadata(ResultMetadataType.ERRORS_CORRECTED, errorsCorrected);
    r.putMetadata(ResultMetadataType.SYMBOLOGY_IDENTIFIER, symId);
    return r;
  }
}
